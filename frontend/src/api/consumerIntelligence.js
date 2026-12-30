import apiClient from './client.js';

export async function getConsumerIntelligenceOverview(options = {}) {
  const client = options.client || apiClient;
  const { data } = await client.get('/consumer/intelligence/overview', {
    signal: options.signal,
  });
  return data;
}

export async function getSmartCartSuggestions(limit = 4, options = {}) {
  const client = options.client || apiClient;
  const safeLimit = Number.isFinite(Number(limit)) && Number(limit) > 0
    ? Math.min(Math.floor(Number(limit)), 8)
    : 4;
  const { data } = await client.get('/consumer/intelligence/cart-suggestions', {
    params: { limit: safeLimit },
    signal: options.signal,
  });
  return Array.isArray(data) ? data : [];
}
