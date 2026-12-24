import test from 'node:test';
import assert from 'node:assert/strict';
import { extractApiError, formatCurrency, formatDateTime, resolveImageUrl } from '../src/api/client.js';
import {
  getAutocompleteSuggestions,
  hasActiveCatalogFilters,
  isRequestCanceled,
  normalizeSearchQuery,
  SEARCH_DEBOUNCE_MS,
} from '../src/utils/productSearch.js';

test('extractApiError prioritizes structured ApiError fieldErrors and message', () => {
  const err = {
    response: {
      data: {
        message: 'Validation failed',
        fieldErrors: { phone: 'Enter a valid 10-digit mobile number' },
      },
    },
  };
  const parsed = extractApiError(err, 'Fallback error');
  assert.equal(parsed.message, 'Validation failed');
  assert.deepEqual(parsed.fieldErrors, { phone: 'Enter a valid 10-digit mobile number' });
});

test('extractApiError falls back cleanly on network errors', () => {
  const parsed = extractApiError({ message: 'Network Error' }, 'Fallback error');
  assert.equal(parsed.message, 'Network Error');
  assert.deepEqual(parsed.fieldErrors, {});
});

test('resolveImageUrl normalizes relative, absolute, and cross-origin API paths', () => {
  assert.equal(resolveImageUrl(''), '');
  assert.equal(resolveImageUrl('https://cdn.example.com/a.jpg'), 'https://cdn.example.com/a.jpg');
  assert.equal(resolveImageUrl('/api/product-images/abc.png'), '/api/product-images/abc.png');
  assert.equal(resolveImageUrl('api/product-images/abc.png'), '/api/product-images/abc.png');
  assert.equal(
    resolveImageUrl('/api/product-images/abc.png', 'https://api.agriconnect.example/api'),
    'https://api.agriconnect.example/api/product-images/abc.png'
  );
});

test('formatCurrency formats INR amounts reliably', () => {
  const formatted = formatCurrency(1250.5);
  assert.match(formatted, /1,250\.5/);
  assert.match(formatCurrency(null), /0/);
});

test('formatDateTime handles empty or invalid strings gracefully', () => {
  assert.equal(formatDateTime(null), '—');
  assert.equal(formatDateTime('not-a-date'), 'not-a-date');
  assert.notEqual(formatDateTime('2026-12-16T08:00:00Z'), '—');
});

test('productSearch helpers normalize queries, detect cancellations, and slice suggestions cleanly', () => {
  assert.equal(SEARCH_DEBOUNCE_MS, 300);
  assert.equal(normalizeSearchQuery('   '), '');
  assert.equal(normalizeSearchQuery('  Organic Mango  '), 'Organic Mango');
  assert.equal(normalizeSearchQuery('x'.repeat(150)).length, 120);

  assert.equal(isRequestCanceled({ code: 'ERR_CANCELED' }), true);
  assert.equal(isRequestCanceled({ name: 'AbortError' }), true);
  assert.equal(isRequestCanceled({ message: 'Network Error' }), false);

  assert.deepEqual(getAutocompleteSuggestions([1, 2, 3, 4, 5, 6, 7], 6), [1, 2, 3, 4, 5, 6]);
  assert.deepEqual(getAutocompleteSuggestions(null), []);

  assert.equal(hasActiveCatalogFilters({ search: '', categorySlug: '', inStockOnly: false }), false);
  assert.equal(hasActiveCatalogFilters({ search: 'tom' }), true);
});
