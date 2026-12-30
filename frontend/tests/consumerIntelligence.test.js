import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {
  MAX_RECENT_PRODUCTS,
  loadRecentProducts,
  recentProductsStorageKey,
  recordRecentProduct,
} from '../src/utils/recentProducts.js';
import {
  MAX_COMPARE_ITEMS,
  canCompareProducts,
  toggleCompareSelection,
} from '../src/utils/productComparison.js';
import { hasActiveCatalogFilters } from '../src/utils/productSearch.js';
import { compareProducts, getProductAlternatives } from '../src/api/productDiscovery.js';
import { getConsumerIntelligenceOverview, getSmartCartSuggestions } from '../src/api/consumerIntelligence.js';

function createMemoryStorage() {
  const store = new Map();
  return {
    getItem: (key) => (store.has(key) ? store.get(key) : null),
    setItem: (key, val) => store.set(key, String(val)),
  };
}

test('recentProducts scopes keys by user and deduplicates bounded entries', () => {
  const storage = createMemoryStorage();
  assert.equal(recentProductsStorageKey('user-1'), 'agriconnect_recent_products:user-1');

  for (let i = 1; i <= 8; i += 1) {
    recordRecentProduct(
      {
        id: `prod-${i}`,
        name: `Produce ${i}`,
        category: { name: 'Vegetables' },
        price: 40 + i,
        unit: 'KG',
        stockStatus: 'IN_STOCK',
      },
      'user-1',
      storage
    );
  }

  recordRecentProduct(
    {
      id: 'prod-2',
      name: 'Produce 2',
      categoryName: 'Vegetables',
      price: 42,
      unit: 'KG',
    },
    'user-1',
    storage
  );

  const items = loadRecentProducts('user-1', storage);
  assert.equal(items.length, MAX_RECENT_PRODUCTS);
  assert.equal(items[0].id, 'prod-2');
  assert.equal(loadRecentProducts('user-2', storage).length, 0);
});

test('productComparison toggles up to 4 items and validates compare readiness', () => {
  let selection = [];
  assert.equal(canCompareProducts(selection), false);

  for (let i = 1; i <= MAX_COMPARE_ITEMS; i += 1) {
    const res = toggleCompareSelection(selection, { id: `p-${i}`, name: `Item ${i}`, price: 10 * i, unit: 'KG' });
    assert.equal(res.limitReached, false);
    selection = res.items;
  }
  assert.equal(selection.length, MAX_COMPARE_ITEMS);
  assert.equal(canCompareProducts(selection), true);

  const overflow = toggleCompareSelection(selection, { id: 'p-5', name: 'Item 5' });
  assert.equal(overflow.limitReached, true);
  assert.equal(overflow.items.length, MAX_COMPARE_ITEMS);

  const removed = toggleCompareSelection(selection, { id: 'p-2' });
  assert.equal(removed.items.length, MAX_COMPARE_ITEMS - 1);
  assert.equal(canCompareProducts(removed.items), true);
});

test('Phase 24 discovery, alternatives, comparison, and cart suggestion API wrappers work cleanly', async () => {
  await assert.rejects(() => compareProducts(['only-one']), /Select between 2 and 4 products/);

  const calls = [];
  const fakeClient = {
    get: async (url, config) => {
      calls.push({ url, config });
      if (url === '/products/compare') {
        return { data: { items: [{ id: 'a' }, { id: 'b' }], lowestPriceProductId: 'a' } };
      }
      if (url === '/products/p1/alternatives') {
        return { data: [{ product: { id: 'p2', name: 'Alt' }, reason: 'In stock', badge: 'In-Stock Alternative' }] };
      }
      if (url === '/consumer/intelligence/overview') {
        return { data: { totalOrders: 2, hasShoppingHistory: true } };
      }
      if (url === '/consumer/intelligence/cart-suggestions') {
        return { data: [{ product: { id: 'p3' }, reason: 'Replacement', badge: 'Replacement' }] };
      }
      throw new Error(`Unexpected URL: ${url}`);
    },
  };

  const compared = await compareProducts(['a', 'b', 'a'], { client: fakeClient });
  assert.equal(compared.items.length, 2);
  assert.equal(calls[0].config.params.ids, 'a,b');

  const alts = await getProductAlternatives('p1', 4, { client: fakeClient });
  assert.equal(alts.length, 1);

  const overview = await getConsumerIntelligenceOverview({ client: fakeClient });
  assert.equal(overview.hasShoppingHistory, true);

  const cartSugg = await getSmartCartSuggestions(4, { client: fakeClient });
  assert.equal(cartSugg.length, 1);
  assert.equal(hasActiveCatalogFilters({ location: 'Pune' }), true);
});

test('Phase 24 UI pages integrate dashboard intelligence, alternatives, comparison, and responsive CSS', () => {
  const home = fs.readFileSync(new URL('../src/pages/HomePage.jsx', import.meta.url), 'utf8');
  const detail = fs.readFileSync(new URL('../src/pages/ProductDetailPage.jsx', import.meta.url), 'utf8');
  const cart = fs.readFileSync(new URL('../src/pages/CartPage.jsx', import.meta.url), 'utf8');
  const dashboard = fs.readFileSync(new URL('../src/pages/ConsumerDashboardPage.jsx', import.meta.url), 'utf8');
  const assistant = fs.readFileSync(new URL('../src/pages/ConsumerAssistantPage.jsx', import.meta.url), 'utf8');
  const css = fs.readFileSync(new URL('../src/styles/components.css', import.meta.url), 'utf8');

  assert.match(home, /ProductComparisonPanel/);
  assert.match(home, /filters\.location/);
  assert.match(detail, /In-Stock Alternatives/);
  assert.match(cart, /Smart Replacements/);
  assert.match(dashboard, /ConsumerIntelligenceSection/);
  assert.match(assistant, /QUICK_SHOPPING_PROMPTS/);
  assert.match(css, /\.compare-grid/);
});
