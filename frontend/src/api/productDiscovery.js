import apiClient from './client.js';
import { MAX_AUTOCOMPLETE_SUGGESTIONS, MAX_SEARCH_LENGTH, normalizeSearchQuery } from '../utils/productSearch.js';

function clampPositiveInt(value, fallback, max) {
  const num = Number(value);
  if (!Number.isFinite(num) || num <= 0) {
    return fallback;
  }
  return Math.min(Math.floor(num), max);
}

function normalizeRecommendationItem(item) {
  if (!item || typeof item !== 'object' || !item.product || typeof item.product !== 'object') {
    return null;
  }
  const reason = typeof item.reason === 'string' && item.reason.trim() ? item.reason.trim() : null;
  const badge = typeof item.badge === 'string' && item.badge.trim() ? item.badge.trim() : null;
  return {
    product: item.product,
    reason,
    badge,
  };
}

export function canFetchConsumerRecommendations(user, isAuthenticated) {
  return Boolean(isAuthenticated && user?.role === 'CONSUMER');
}

export async function getProductSuggestions(query, limit = MAX_AUTOCOMPLETE_SUGGESTIONS, options = {}) {
  const normalized = normalizeSearchQuery(query, MAX_SEARCH_LENGTH);
  if (!normalized) {
    return {
      query: '',
      fuzzyMatched: false,
      products: [],
      categories: [],
    };
  }

  const client = options.client || apiClient;
  const safeLimit = clampPositiveInt(limit, MAX_AUTOCOMPLETE_SUGGESTIONS, 10);
  const { data } = await client.get('/products/suggestions', {
    params: { q: normalized, limit: safeLimit },
    signal: options.signal,
  });

  if (!data || typeof data !== 'object' || !Array.isArray(data.products) || !Array.isArray(data.categories)) {
    throw new Error('Unexpected response structure from product suggestions endpoint.');
  }

  return {
    query: typeof data.query === 'string' ? data.query : normalized,
    fuzzyMatched: Boolean(data.fuzzyMatched),
    products: data.products,
    categories: data.categories,
  };
}

export async function getTrendingProducts(limit = 8, options = {}) {
  const client = options.client || apiClient;
  const safeLimit = clampPositiveInt(limit, 8, 20);
  const { data } = await client.get('/products/trending', {
    params: { limit: safeLimit },
    signal: options.signal,
  });

  if (!data || typeof data !== 'object' || !Array.isArray(data.products)) {
    throw new Error('Unexpected response structure from trending products endpoint.');
  }

  return {
    popularitySignalsActive: Boolean(data.popularitySignalsActive),
    products: data.products.map(normalizeRecommendationItem).filter(Boolean),
  };
}

export async function getConsumerRecommendations(limit = 8, options = {}) {
  const client = options.client || apiClient;
  const safeLimit = clampPositiveInt(limit, 8, 20);
  const { data } = await client.get('/consumer/recommendations', {
    params: { limit: safeLimit },
    signal: options.signal,
  });

  if (!Array.isArray(data)) {
    throw new Error('Unexpected response structure from consumer recommendations endpoint.');
  }

  return data.map(normalizeRecommendationItem).filter(Boolean);
}

export async function getRelatedProducts(productId, limit = 4, options = {}) {
  if (!productId) {
    return [];
  }
  const client = options.client || apiClient;
  const safeLimit = clampPositiveInt(limit, 4, 12);
  const { data } = await client.get(`/products/${productId}/related`, {
    params: { limit: safeLimit },
    signal: options.signal,
  });

  if (!Array.isArray(data)) {
    throw new Error('Unexpected response structure from related products endpoint.');
  }

  const targetId = String(productId);
  return data
    .map(normalizeRecommendationItem)
    .filter((item) => item && String(item.product.id) !== targetId);
}

export async function getProductAlternatives(productId, limit = 4, options = {}) {
  if (!productId) {
    return [];
  }
  const client = options.client || apiClient;
  const safeLimit = clampPositiveInt(limit, 4, 12);
  const { data } = await client.get(`/products/${productId}/alternatives`, {
    params: { limit: safeLimit },
    signal: options.signal,
  });

  if (!Array.isArray(data)) {
    throw new Error('Unexpected response structure from product alternatives endpoint.');
  }

  const targetId = String(productId);
  return data
    .map(normalizeRecommendationItem)
    .filter((item) => item && String(item.product.id) !== targetId);
}

export async function compareProducts(productIds = [], options = {}) {
  const uniqueIds = Array.from(new Set((productIds || []).map((id) => String(id).trim()).filter(Boolean)));
  if (uniqueIds.length < 2 || uniqueIds.length > 4) {
    throw new Error('Select between 2 and 4 products to compare.');
  }
  const client = options.client || apiClient;
  const { data } = await client.get('/products/compare', {
    params: { ids: uniqueIds.join(',') },
    signal: options.signal,
  });
  if (!data || typeof data !== 'object' || !Array.isArray(data.items)) {
    throw new Error('Unexpected response structure from product comparison endpoint.');
  }
  return data;
}
