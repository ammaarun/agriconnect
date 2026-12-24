export const SEARCH_DEBOUNCE_MS = 300;
export const MAX_SEARCH_LENGTH = 120;
export const MAX_AUTOCOMPLETE_SUGGESTIONS = 6;

export function normalizeSearchQuery(rawValue, maxLength = MAX_SEARCH_LENGTH) {
  if (typeof rawValue !== 'string') return '';
  const trimmed = rawValue.trim();
  if (!trimmed) return '';
  return trimmed.slice(0, maxLength);
}

export function isRequestCanceled(error) {
  if (!error) return false;
  return (
    error.code === 'ERR_CANCELED' ||
    error.name === 'CanceledError' ||
    error.name === 'AbortError'
  );
}

export function getAutocompleteSuggestions(items, limit = MAX_AUTOCOMPLETE_SUGGESTIONS) {
  if (!Array.isArray(items) || limit <= 0) return [];
  return items.slice(0, limit);
}

export function hasActiveCatalogFilters(filters) {
  if (!filters) return false;
  return Boolean(
    filters.search ||
      filters.categorySlug ||
      filters.minPrice ||
      filters.maxPrice ||
      filters.farmingType ||
      filters.inStockOnly
  );
}
