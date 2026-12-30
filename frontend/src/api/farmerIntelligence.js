import apiClient from './client.js';

export async function getFarmerIntelligenceOverview() {
  const { data } = await apiClient.get('/farmer/intelligence/overview');
  return data;
}

export async function getFarmerInventoryInsights(windowDays = 30) {
  const safeDays = Math.min(Math.max(Number(windowDays) || 30, 7), 90);
  const { data } = await apiClient.get('/farmer/intelligence/inventory', {
    params: { windowDays: safeDays },
  });
  return data;
}

export async function getFarmerSalesAnalytics(windowDays = 30) {
  const safeDays = Math.min(Math.max(Number(windowDays) || 30, 7), 90);
  const { data } = await apiClient.get('/farmer/intelligence/sales', {
    params: { windowDays: safeDays },
  });
  return data;
}

export async function askFarmerAssistant(prompt, focusArea = '') {
  const { data } = await apiClient.post('/farmer/intelligence/assistant/ask', {
    prompt: (prompt || '').trim(),
    focusArea: (focusArea || '').trim() || null,
  });
  return data;
}

export async function analyzeProductListing(payload) {
  const { data } = await apiClient.post('/farmer/intelligence/listing-assistant', payload);
  return data;
}

export function getListingQualityBadgeClass(status) {
  switch (status) {
    case 'PASS':
      return 'badge-green';
    case 'IMPROVE':
      return 'badge-orange';
    case 'WARN':
      return 'badge-red';
    default:
      return 'badge-neutral';
  }
}

export const FARMER_ASSISTANT_PROMPTS = [
  'Which products are selling best?',
  'Which products have low inventory?',
  'What should I restock?',
  'How are my sales performing?',
  'Which products are not receiving orders?',
  'What can I improve in my product listings?',
  'How can I improve my marketplace visibility?',
];

export function getPerformanceTierBadgeClass(tier) {
  switch (tier) {
    case 'TOP_PERFORMER':
      return 'badge-green';
    case 'STEADY':
      return 'badge-blue';
    case 'SLOW_MOVING':
      return 'badge-orange';
    case 'NO_ORDERS':
      return 'badge-red';
    default:
      return 'badge-neutral';
  }
}

export function getTrendDirectionBadgeClass(direction) {
  switch (direction) {
    case 'UP':
      return 'badge-green';
    case 'DOWN':
      return 'badge-red';
    case 'STEADY':
      return 'badge-blue';
    default:
      return 'badge-neutral';
  }
}

export function getHealthBadgeClass(healthStatus) {
  switch (healthStatus) {
    case 'OUT_OF_STOCK':
      return 'badge-red';
    case 'LOW_STOCK':
    case 'EXPIRING_SOON':
      return 'badge-orange';
    case 'WATCH':
      return 'badge-blue';
    case 'HEALTHY':
      return 'badge-green';
    default:
      return 'badge-neutral';
  }
}

export function buildRestockDraft(insight, windowDays = 30) {
  if (!insight || !insight.productId) {
    return { productId: null, type: 'RESTOCK', quantityChange: '', note: '' };
  }
  const hasSuggestion =
    Boolean(insight.sufficientDemandData) && Number(insight.suggestedRestockQuantity || 0) > 0;
  const qty = hasSuggestion ? String(insight.suggestedRestockQuantity) : '10';
  const note = hasSuggestion
    ? `Farmer-approved restock (est. 14d cover from ${windowDays}d demand)`
    : 'Farmer-approved manual restock';
  return {
    productId: insight.productId,
    productName: insight.productName,
    type: 'RESTOCK',
    quantityChange: qty,
    note,
    isEstimatedSuggestion: hasSuggestion,
  };
}

export function getActiveTrendPoints(trends) {
  if (!Array.isArray(trends)) {
    return [];
  }
  return trends.filter((point) => Number(point?.orderCount || 0) > 0);
}

export function computeMaxTrendRevenue(trends) {
  if (!Array.isArray(trends) || trends.length === 0) {
    return 0;
  }
  return trends.reduce((max, point) => {
    const combined = Number(point?.verifiedPaidRevenue || 0) + Number(point?.pendingSettlementRevenue || 0);
    return combined > max ? combined : max;
  }, 0);
}
