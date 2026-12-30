const STORAGE_PREFIX = 'agriconnect_recent_products';
export const MAX_RECENT_PRODUCTS = 6;

function resolveStorage(storage) {
  if (storage) return storage;
  if (typeof window !== 'undefined' && window.localStorage) {
    return window.localStorage;
  }
  return null;
}

export function recentProductsStorageKey(userId) {
  const scope = userId && String(userId).trim() ? String(userId).trim() : 'guest';
  return `${STORAGE_PREFIX}:${scope}`;
}

export function loadRecentProducts(userId, storage) {
  const target = resolveStorage(storage);
  if (!target) return [];
  try {
    const raw = target.getItem(recentProductsStorageKey(userId));
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((entry) => entry && typeof entry.id === 'string' && typeof entry.name === 'string')
      .slice(0, MAX_RECENT_PRODUCTS);
  } catch {
    return [];
  }
}

export function recordRecentProduct(product, userId, storage) {
  if (!product || !product.id || !product.name) return [];
  const target = resolveStorage(storage);
  const existing = loadRecentProducts(userId, target);
  const entry = {
    id: String(product.id),
    name: product.name,
    categoryName: product.category?.name || product.categoryName || 'Produce',
    price: product.price ?? null,
    unit: product.unit || '',
    stockStatus: product.stockStatus || 'IN_STOCK',
    primaryImageUrl: product.images?.find((img) => img.primary)?.imageUrl || product.images?.[0]?.imageUrl || product.primaryImageUrl || null,
    viewedAt: new Date().toISOString(),
  };

  const next = [entry, ...existing.filter((item) => item.id !== entry.id)].slice(0, MAX_RECENT_PRODUCTS);
  if (target) {
    try {
      target.setItem(recentProductsStorageKey(userId), JSON.stringify(next));
    } catch {
      // Ignore quota/storage errors safely
    }
  }
  return next;
}
