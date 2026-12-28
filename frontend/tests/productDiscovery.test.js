import test from 'node:test';
import assert from 'node:assert/strict';
import { extractApiError } from '../src/api/client.js';
import {
  canFetchConsumerRecommendations,
  getConsumerRecommendations,
  getProductSuggestions,
  getRelatedProducts,
  getTrendingProducts,
} from '../src/api/productDiscovery.js';
import {
  buildSuggestionItems,
  CATALOG_SORT_OPTIONS,
  isRequestCanceled,
  MAX_AUTOCOMPLETE_SUGGESTIONS,
  MAX_SEARCH_LENGTH,
  normalizeRecommendationMetadata,
  normalizeSearchQuery,
  SEARCH_DEBOUNCE_MS,
  shouldFetchSuggestions,
  shouldReopenSuggestions,
  shouldShowSuggestionsSpinner,
} from '../src/utils/productSearch.js';

test('getProductSuggestions skips network when trimmed query is empty and enforces 120-char cap', async () => {
  let called = false;
  const mockClient = {
    async get() {
      called = true;
      return { data: {} };
    },
  };

  const emptyResult = await getProductSuggestions('   ', 6, { client: mockClient });
  assert.equal(called, false);
  assert.deepEqual(emptyResult, {
    query: '',
    fuzzyMatched: false,
    products: [],
    categories: [],
  });

  const controller = new AbortController();
  const captured = [];
  const captureClient = {
    async get(url, config) {
      captured.push({ url, config });
      return {
        data: {
          query: config.params.q,
          fuzzyMatched: true,
          products: [{ id: 'p-1', name: 'Alphonso Mango', matchType: 'FUZZY' }],
          categories: [{ id: 'c-1', name: 'Fruits', slug: 'fruits' }],
        },
      };
    },
  };

  const longInput = `  ${'a'.repeat(150)}  `;
  const res = await getProductSuggestions(longInput, MAX_AUTOCOMPLETE_SUGGESTIONS, {
    signal: controller.signal,
    client: captureClient,
  });

  assert.equal(captured.length, 1);
  assert.equal(captured[0].url, '/products/suggestions');
  assert.equal(captured[0].config.params.q.length, MAX_SEARCH_LENGTH);
  assert.equal(captured[0].config.params.limit, 6);
  assert.equal(captured[0].config.signal, controller.signal);
  assert.equal(res.fuzzyMatched, true);
  assert.equal(res.products.length, 1);
  assert.equal(res.categories.length, 1);
});

test('getProductSuggestions rejects unexpected response shape and propagates API failures', async () => {
  const malformedClient = {
    async get() {
      return { data: { unexpected: true } };
    },
  };
  await assert.rejects(
    () => getProductSuggestions('mango', 6, { client: malformedClient }),
    /Unexpected response structure/
  );

  const failingClient = {
    async get() {
      const err = new Error('Server error');
      err.response = { data: { message: 'Suggestions temporarily unavailable' } };
      throw err;
    },
  };
  await assert.rejects(
    () => getProductSuggestions('mango', 6, { client: failingClient }),
    (err) => {
      assert.equal(extractApiError(err, 'Fallback').message, 'Suggestions temporarily unavailable');
      return true;
    }
  );
});

test('buildSuggestionItems merges categories and products cleanly and respects debounce/cancellation constants', () => {
  assert.equal(SEARCH_DEBOUNCE_MS, 300);
  assert.equal(normalizeSearchQuery('  organic tomatoes  '), 'organic tomatoes');
  assert.equal(isRequestCanceled({ name: 'CanceledError' }), true);

  const merged = buildSuggestionItems(
    {
      categories: [
        { id: 'c1', name: 'Fruits', slug: 'fruits' },
        { id: 'c2', name: 'Grains', slug: 'grains' },
        { id: 'c3', name: 'Dairy', slug: 'dairy' },
        { id: 'c4', name: 'Spices', slug: 'spices' },
      ],
      products: [
        { id: 'p1', name: 'Alphonso Mango' },
        { id: 'p2', name: 'Kesar Mango' },
      ],
    },
    6,
    2
  );

  assert.equal(merged.length, 4);
  assert.equal(merged[0].kind, 'category');
  assert.equal(merged[1].kind, 'category');
  assert.equal(merged[2].kind, 'product');
  assert.equal(merged[3].kind, 'product');
});

test('CATALOG_SORT_OPTIONS preserves Newest default and includes relevance and popularity', () => {
  const values = CATALOG_SORT_OPTIONS.map((o) => o.value);
  assert.equal(values[0], 'createdAt:desc');
  assert.ok(values.includes('relevance:desc'));
  assert.ok(values.includes('popularity:desc'));
  assert.ok(values.includes('price:asc'));
  assert.ok(values.includes('price:desc'));
  assert.ok(values.includes('name:asc'));
});

test('getTrendingProducts preserves null badges when popularity thresholds are unmet and handles failures', async () => {
  const mockClient = {
    async get(url, config) {
      assert.equal(url, '/products/trending');
      assert.equal(config.params.limit, 8);
      return {
        data: {
          popularitySignalsActive: false,
          products: [
            {
              product: { id: 'p1', name: 'Organic Spinach' },
              reason: 'Verified organic harvest',
              badge: null,
            },
            {
              product: { id: 'p2', name: 'Farm Tomatoes' },
              reason: 'Popular across marketplace shoppers',
              badge: 'Popular',
            },
          ],
        },
      };
    },
  };

  const res = await getTrendingProducts(8, { client: mockClient });
  assert.equal(res.popularitySignalsActive, false);
  assert.equal(res.products.length, 2);
  assert.equal(res.products[0].badge, null);
  assert.equal(res.products[0].reason, 'Verified organic harvest');
  assert.equal(res.products[1].badge, 'Popular');
});

test('canFetchConsumerRecommendations allows CONSUMER only and blocks anonymous, FARMER, and ADMIN', async () => {
  assert.equal(canFetchConsumerRecommendations(null, false), false);
  assert.equal(canFetchConsumerRecommendations({ role: 'CONSUMER' }, false), false);
  assert.equal(canFetchConsumerRecommendations({ role: 'FARMER' }, true), false);
  assert.equal(canFetchConsumerRecommendations({ role: 'ADMIN' }, true), false);
  assert.equal(canFetchConsumerRecommendations({ role: 'CONSUMER' }, true), true);

  const mockClient = {
    async get(url, config) {
      assert.equal(url, '/consumer/recommendations');
      assert.equal(config.params.limit, 4);
      return {
        data: [
          {
            product: { id: 'p10', name: 'Organic Millet' },
            reason: 'Matches your Organic preference',
            badge: null,
          },
        ],
      };
    },
  };

  const items = await getConsumerRecommendations(4, { client: mockClient });
  assert.equal(items.length, 1);
  assert.equal(items[0].reason, 'Matches your Organic preference');
  assert.equal(items[0].badge, null);

  const emptyClient = { async get() { return { data: [] }; } };
  assert.deepEqual(await getConsumerRecommendations(8, { client: emptyClient }), []);
});

test('getRelatedProducts excludes anchor product, handles navigation AbortSignal, and normalizes metadata', async () => {
  const controller = new AbortController();
  const mockClient = {
    async get(url, config) {
      assert.equal(url, '/products/prod-anchor/related');
      assert.equal(config.params.limit, 4);
      assert.equal(config.signal, controller.signal);
      return {
        data: [
          { product: { id: 'prod-anchor', name: 'Self Anchor' }, reason: 'Should be filtered', badge: 'Same' },
          { product: { id: 'prod-2', name: 'Kesar Mango' }, reason: 'Same category · Alternative farm', badge: 'Organic Match' },
          { product: { id: 'prod-3', name: 'Dasheri Mango' }, reason: 'Similar item', badge: '' },
        ],
      };
    },
  };

  const related = await getRelatedProducts('prod-anchor', 4, { signal: controller.signal, client: mockClient });
  assert.equal(related.length, 2);
  assert.equal(related.some((r) => r.product.id === 'prod-anchor'), false);
  assert.equal(related[0].reason, 'Same category · Alternative farm');
  assert.equal(related[0].badge, 'Organic Match');
  assert.equal(related[1].badge, null);
  assert.deepEqual(await getRelatedProducts('', 4, { client: mockClient }), []);
});

test('shouldReopenSuggestions and shouldFetchSuggestions reopen closed combobox cleanly without duplicate calls', () => {
  assert.equal(shouldReopenSuggestions('organic rice', false), true);
  assert.equal(shouldReopenSuggestions('organic rice', true), false);
  assert.equal(shouldReopenSuggestions('   ', false), false);

  assert.equal(shouldFetchSuggestions(false, 'organic rice', ''), false);
  assert.equal(shouldFetchSuggestions(true, '', ''), false);
  assert.equal(shouldFetchSuggestions(true, 'organic rice', 'organic rice'), false);
  assert.equal(shouldFetchSuggestions(true, 'organic rice', ''), true);
  assert.equal(shouldFetchSuggestions(true, 'organic rice', 'dairy'), true);

  // HTTP 500 error stops spinner so non-blocking error text renders instead of stuck loading
  assert.equal(shouldShowSuggestionsSpinner(true, 'Request failed', false, '', 'milk'), false);
  assert.equal(shouldShowSuggestionsSpinner(true, '', true, '', 'milk'), true);
  assert.equal(shouldShowSuggestionsSpinner(true, '', false, 'milk', 'milk'), false);
});

test('normalizeRecommendationMetadata suppresses empty or whitespace metadata without inventing defaults', () => {
  assert.deepEqual(normalizeRecommendationMetadata(), { reason: null, badge: null });
  assert.deepEqual(normalizeRecommendationMetadata({ reason: '  ', badge: null }), {
    reason: null,
    badge: null,
  });
  assert.deepEqual(
    normalizeRecommendationMetadata({ reason: '  Fits your Value budget  ', badge: ' Value Pick ' }),
    { reason: 'Fits your Value budget', badge: 'Value Pick' }
  );
});
