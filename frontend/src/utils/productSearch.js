export const SEARCH_DEBOUNCE_MS = 300;
export const MAX_SEARCH_LENGTH = 120;
export const MAX_AUTOCOMPLETE_SUGGESTIONS = 6;

export const CATALOG_SORT_OPTIONS = [
  { value: 'createdAt:desc', label: 'Newest Arrivals' },
  { value: 'relevance:desc', label: 'Most Relevant' },
  { value: 'popularity:desc', label: 'Popularity' },
  { value: 'price:asc', label: 'Price: Low to High' },
  { value: 'price:desc', label: 'Price: High to Low' },
  { value: 'name:asc', label: 'Name: A to Z' },
];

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

export function buildSuggestionItems(
  suggestionsData,
  maxProducts = MAX_AUTOCOMPLETE_SUGGESTIONS,
  maxCategories = 3
) {
  if (!suggestionsData || typeof suggestionsData !== 'object') {
    return [];
  }
  const items = [];
  const categories = Array.isArray(suggestionsData.categories)
    ? suggestionsData.categories.slice(0, maxCategories)
    : [];
  const products = Array.isArray(suggestionsData.products)
    ? suggestionsData.products.slice(0, maxProducts)
    : [];

  for (const category of categories) {
    if (category && category.slug) {
      items.push({
        key: `cat-${category.id || category.slug}`,
        kind: 'category',
        data: category,
      });
    }
  }
  for (const product of products) {
    if (product && product.id) {
      items.push({
        key: `prod-${product.id}`,
        kind: 'product',
        data: product,
      });
    }
  }
  return items;
}

export function normalizeRecommendationMetadata(meta = {}) {
  const reason = typeof meta?.reason === 'string' && meta.reason.trim() ? meta.reason.trim() : null;
  const badge = typeof meta?.badge === 'string' && meta.badge.trim() ? meta.badge.trim() : null;
  return { reason, badge };
}

export function shouldReopenSuggestions(rawValue, isOpen) {
  return !isOpen && normalizeSearchQuery(rawValue).length > 0;
}

export function shouldFetchSuggestions(showAutocomplete, normalizedQuery, lastSuccessfulQuery) {
  if (!showAutocomplete || !normalizedQuery) {
    return false;
  }
  return lastSuccessfulQuery !== normalizedQuery;
}

export function shouldShowSuggestionsSpinner(
  showAutocomplete,
  suggestionsError,
  suggestionsLoading,
  fetchedQuery,
  normalizedQuery
) {
  return Boolean(
    showAutocomplete &&
      !suggestionsError &&
      (suggestionsLoading || fetchedQuery !== normalizedQuery)
  );
}

export function hasActiveCatalogFilters(filters) {
  if (!filters) return false;
  return Boolean(
    filters.search ||
      filters.categorySlug ||
      filters.minPrice ||
      filters.maxPrice ||
      filters.farmingType ||
      filters.inStockOnly ||
      filters.location
  );
}
