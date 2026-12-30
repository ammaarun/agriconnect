import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import apiClient, {
  DEFAULT_REQUEST_TIMEOUT_MS,
  extractApiError,
  formatCurrency,
  formatDateTime,
  isJwtExpired,
  resolveImageUrl,
  resolveValidAuthToken,
  TOKEN_STORAGE_KEY,
  USER_STORAGE_KEY,
} from '../src/api/client.js';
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

function buildFakeJwt(expSeconds) {
  const header = Buffer.from(JSON.stringify({ alg: 'HS256', typ: 'JWT' })).toString('base64url');
  const payload = Buffer.from(JSON.stringify({ sub: 'u-1', exp: expSeconds })).toString('base64url');
  return `${header}.${payload}.fakesig`;
}

test('client prunes expired JWTs without attaching them to public catalog requests and preserves valid tokens', () => {
  const expiredToken = buildFakeJwt(1000);
  const validToken = buildFakeJwt(9999999999);

  assert.equal(isJwtExpired(expiredToken, 2000), true);
  assert.equal(isJwtExpired(validToken, 2000), false);

  const store = new Map([
    [TOKEN_STORAGE_KEY, expiredToken],
    [USER_STORAGE_KEY, JSON.stringify({ userId: 'u-1' })],
  ]);
  const storage = {
    getItem: (k) => (store.has(k) ? store.get(k) : null),
    removeItem: (k) => store.delete(k),
  };

  let expiredNotified = false;
  assert.equal(
    resolveValidAuthToken(storage, () => { expiredNotified = true; }, 2000),
    null
  );
  assert.equal(expiredNotified, true);
  assert.equal(store.has(TOKEN_STORAGE_KEY), false);
  assert.equal(store.has(USER_STORAGE_KEY), false);

  store.set(TOKEN_STORAGE_KEY, validToken);
  assert.equal(resolveValidAuthToken(storage, null, 2000), validToken);
});

test('apiClient configures 20s timeout and formats timeout errors gracefully', () => {
  assert.equal(DEFAULT_REQUEST_TIMEOUT_MS, 20000);
  assert.equal(apiClient.defaults.timeout, 20000);
  const parsed = extractApiError({ code: 'ECONNABORTED', message: 'timeout of 20000ms exceeded' });
  assert.match(parsed.message, /timed out/i);
});

test('vercel security headers and React ErrorBoundary fallback are safely configured', () => {
  const vercelRaw = fs.readFileSync(new URL('../vercel.json', import.meta.url), 'utf8');
  const vercelConfig = JSON.parse(vercelRaw);
  const allHeaders = vercelConfig.headers.flatMap((rule) => rule.headers.map((h) => `${h.key}:${h.value}`)).join('\n');
  assert.match(allHeaders, /Content-Security-Policy:/);
  assert.match(allHeaders, /X-Content-Type-Options:nosniff/);
  assert.match(allHeaders, /X-Frame-Options:DENY/);
  assert.match(allHeaders, /Referrer-Policy:/);
  assert.match(allHeaders, /Permissions-Policy:/);

  const errorBoundarySrc = fs.readFileSync(new URL('../src/components/ErrorBoundary.jsx', import.meta.url), 'utf8');
  const appSrc = fs.readFileSync(new URL('../src/App.jsx', import.meta.url), 'utf8');
  assert.match(errorBoundarySrc, /Something went wrong/);
  assert.match(errorBoundarySrc, /Reload Page/);
  assert.match(appSrc, /<ErrorBoundary>/);
});
