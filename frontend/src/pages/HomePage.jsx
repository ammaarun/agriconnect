import { useCallback, useEffect, useId, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import apiClient, { extractApiError, formatCurrency, resolveImageUrl } from '../api/client';
import {
  canFetchConsumerRecommendations,
  compareProducts,
  getConsumerRecommendations,
  getProductSuggestions,
  getTrendingProducts,
} from '../api/productDiscovery';
import { useAuth } from '../context/AuthContext';
import { useCart } from '../context/CartContext';
import ProductCard from '../components/ProductCard';
import ProductComparisonPanel from '../components/ProductComparisonPanel';
import ProductDiscoveryShelf from '../components/ProductDiscoveryShelf';
import StatusBadge from '../components/StatusBadge';
import {
  canCompareProducts,
  MAX_COMPARE_ITEMS,
  toggleCompareSelection,
} from '../utils/productComparison';
import {
  buildSuggestionItems,
  CATALOG_SORT_OPTIONS,
  hasActiveCatalogFilters,
  isRequestCanceled,
  MAX_AUTOCOMPLETE_SUGGESTIONS,
  MAX_SEARCH_LENGTH,
  normalizeSearchQuery,
  SEARCH_DEBOUNCE_MS,
  shouldFetchSuggestions,
  shouldReopenSuggestions,
  shouldShowSuggestionsSpinner,
} from '../utils/productSearch';

const EMPTY_SUGGESTIONS = { query: '', fuzzyMatched: false, products: [], categories: [] };

export default function HomePage() {
  const { user, isAuthenticated } = useAuth();
  const { addToCart, addToWishlist } = useCart();
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const isConsumer = canFetchConsumerRecommendations(user, isAuthenticated);

  const searchInputId = useId();
  const listboxId = useId();
  const searchBoxRef = useRef(null);
  const searchInputRef = useRef(null);
  const lastFetchedSuggestionQueryRef = useRef('');

  const initialCategorySlug = searchParams.get('category') || searchParams.get('categorySlug') || '';

  const [categories, setCategories] = useState([]);
  const [productsPage, setProductsPage] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [loading, setLoading] = useState(true);
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');

  const [compareSelection, setCompareSelection] = useState([]);
  const [comparisonData, setComparisonData] = useState(null);
  const [comparisonLoading, setComparisonLoading] = useState(false);
  const [comparisonError, setComparisonError] = useState('');

  const [searchInput, setSearchInput] = useState('');
  const [suggestionsOpen, setSuggestionsOpen] = useState(false);
  const [suggestionsData, setSuggestionsData] = useState(EMPTY_SUGGESTIONS);
  const [suggestionsLoading, setSuggestionsLoading] = useState(false);
  const [suggestionsError, setSuggestionsError] = useState('');
  const [activeSuggestionIdx, setActiveSuggestionIdx] = useState(-1);

  const [trendingData, setTrendingData] = useState({ popularitySignalsActive: false, products: [] });
  const [trendingLoading, setTrendingLoading] = useState(true);
  const [trendingError, setTrendingError] = useState('');

  const [recommendedItems, setRecommendedItems] = useState([]);
  const [recommendedLoading, setRecommendedLoading] = useState(false);
  const [recommendedError, setRecommendedError] = useState('');

  const [filters, setFilters] = useState({
    search: '',
    categorySlug: initialCategorySlug,
    minPrice: '',
    maxPrice: '',
    farmingType: '',
    inStockOnly: false,
    location: '',
    sortBy: 'createdAt',
    sortDir: 'desc',
    page: 0,
  });

  const normalizedInput = normalizeSearchQuery(searchInput);
  const searchPending = normalizedInput !== filters.search;
  const suggestionItems = normalizedInput ? buildSuggestionItems(suggestionsData, MAX_AUTOCOMPLETE_SUGGESTIONS) : [];
  const showAutocomplete = suggestionsOpen && normalizedInput.length > 0;
  const suggestionsFetching = shouldShowSuggestionsSpinner(
    showAutocomplete,
    suggestionsError,
    suggestionsLoading,
    suggestionsData.query,
    normalizedInput
  );

  useEffect(() => {
    apiClient
      .get('/categories')
      .then((res) => setCategories(res.data || []))
      .catch(() => setCategories([]));
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    setTrendingLoading(true);
    setTrendingError('');
    getTrendingProducts(8, { signal: controller.signal })
      .then((data) => setTrendingData(data))
      .catch((err) => {
        if (!isRequestCanceled(err)) {
          setTrendingError(extractApiError(err, 'Trending produce unavailable.').message);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setTrendingLoading(false);
        }
      });
    return () => controller.abort();
  }, []);

  useEffect(() => {
    if (!isConsumer) {
      setRecommendedItems([]);
      setRecommendedLoading(false);
      setRecommendedError('');
      return undefined;
    }

    const controller = new AbortController();
    setRecommendedLoading(true);
    setRecommendedError('');
    getConsumerRecommendations(8, { signal: controller.signal })
      .then((items) => setRecommendedItems(items))
      .catch((err) => {
        if (!isRequestCanceled(err)) {
          setRecommendedError(extractApiError(err, 'Could not load personalized picks.').message);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setRecommendedLoading(false);
        }
      });
    return () => controller.abort();
  }, [isConsumer]);

  useEffect(() => {
    if (normalizedInput === filters.search) {
      return undefined;
    }
    const timer = setTimeout(() => {
      setFilters((prev) => ({ ...prev, search: normalizedInput, page: 0 }));
    }, SEARCH_DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [normalizedInput, filters.search]);

  useEffect(() => {
    if (!showAutocomplete) {
      setSuggestionsLoading(false);
      setSuggestionsError('');
      return undefined;
    }
    if (!shouldFetchSuggestions(showAutocomplete, normalizedInput, lastFetchedSuggestionQueryRef.current)) {
      setSuggestionsLoading(false);
      setSuggestionsError('');
      return undefined;
    }

    const controller = new AbortController();
    setSuggestionsLoading(true);
    setSuggestionsError('');

    const timer = setTimeout(() => {
      getProductSuggestions(normalizedInput, MAX_AUTOCOMPLETE_SUGGESTIONS, { signal: controller.signal })
        .then((data) => {
          lastFetchedSuggestionQueryRef.current = normalizedInput;
          setSuggestionsData(data);
        })
        .catch((err) => {
          if (!isRequestCanceled(err)) {
            lastFetchedSuggestionQueryRef.current = '';
            setSuggestionsData(EMPTY_SUGGESTIONS);
            setSuggestionsError(extractApiError(err, 'Could not load suggestions.').message);
          }
        })
        .finally(() => {
          if (!controller.signal.aborted) {
            setSuggestionsLoading(false);
          }
        });
    }, SEARCH_DEBOUNCE_MS);

    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [normalizedInput, showAutocomplete]);

  useEffect(() => {
    if (!showAutocomplete) {
      return undefined;
    }
    const handlePointerDown = (event) => {
      if (searchBoxRef.current && !searchBoxRef.current.contains(event.target)) {
        setSuggestionsOpen(false);
        setActiveSuggestionIdx(-1);
      }
    };
    document.addEventListener('pointerdown', handlePointerDown);
    return () => document.removeEventListener('pointerdown', handlePointerDown);
  }, [showAutocomplete]);

  const fetchProducts = useCallback(async (signal) => {
    setLoading(true);
    setErrorMsg('');
    try {
      const params = {
        page: filters.page,
        size: 12,
        sortBy: filters.sortBy,
        sortDir: filters.sortDir,
      };
      if (filters.search) params.search = filters.search;
      if (filters.categorySlug) params.categorySlug = filters.categorySlug;
      if (filters.minPrice) params.minPrice = filters.minPrice;
      if (filters.maxPrice) params.maxPrice = filters.maxPrice;
      if (filters.farmingType) params.farmingType = filters.farmingType;
      if (filters.inStockOnly) params.inStockOnly = true;
      if (filters.location && filters.location.trim()) params.location = filters.location.trim();

      const { data } = await apiClient.get('/products', { params, signal });
      setProductsPage(data);
    } catch (err) {
      if (isRequestCanceled(err)) {
        return;
      }
      setErrorMsg(extractApiError(err, 'Could not load products.').message);
    } finally {
      if (!signal?.aborted) {
        setLoading(false);
      }
    }
  }, [filters]);

  useEffect(() => {
    const controller = new AbortController();
    fetchProducts(controller.signal);
    return () => controller.abort();
  }, [fetchProducts]);

  const applyCategoryFilter = (slug) => {
    setFilters((prev) => ({ ...prev, categorySlug: slug, page: 0 }));
    if (slug) {
      setSearchParams({ category: slug }, { replace: true });
    } else if (searchParams.has('category')) {
      setSearchParams({}, { replace: true });
    }
  };

  const handleSearchChange = (e) => {
    const nextValue = e.target.value;
    setSearchInput(nextValue);
    setActiveSuggestionIdx(-1);
    const hasText = normalizeSearchQuery(nextValue).length > 0;
    setSuggestionsOpen(hasText);
    if (!hasText) {
      setSuggestionsData(EMPTY_SUGGESTIONS);
      setSuggestionsError('');
    }
  };

  const handleClearSearch = () => {
    lastFetchedSuggestionQueryRef.current = '';
    setSearchInput('');
    setActiveSuggestionIdx(-1);
    setSuggestionsOpen(false);
    setSuggestionsData(EMPTY_SUGGESTIONS);
    setSuggestionsError('');
    setFilters((prev) => ({ ...prev, search: '', page: 0 }));
    searchInputRef.current?.focus();
  };

  const handleResetAllFilters = () => {
    lastFetchedSuggestionQueryRef.current = '';
    setSearchInput('');
    setActiveSuggestionIdx(-1);
    setSuggestionsOpen(false);
    setSuggestionsData(EMPTY_SUGGESTIONS);
    setSuggestionsError('');
    setFilters((prev) => ({
      ...prev,
      search: '',
      categorySlug: '',
      minPrice: '',
      maxPrice: '',
      farmingType: '',
      inStockOnly: false,
      location: '',
      page: 0,
    }));
    if (searchParams.has('category')) {
      setSearchParams({}, { replace: true });
    }
  };

  const handleSelectSuggestion = (item) => {
    setSuggestionsOpen(false);
    setActiveSuggestionIdx(-1);
    if (item.kind === 'category') {
      setSearchInput('');
      setSuggestionsData(EMPTY_SUGGESTIONS);
      setFilters((prev) => ({ ...prev, search: '', categorySlug: item.data.slug, page: 0 }));
      setSearchParams({ category: item.data.slug }, { replace: true });
      return;
    }
    navigate(`/products/${item.data.id}`);
  };

  const handleSearchKeyDown = (e) => {
    if (e.nativeEvent?.isComposing) {
      return;
    }
    if (e.key === 'Escape') {
      if (suggestionsOpen) {
        e.preventDefault();
        setSuggestionsOpen(false);
        setActiveSuggestionIdx(-1);
      }
      return;
    }
    if (!showAutocomplete || suggestionItems.length === 0) {
      return;
    }
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setActiveSuggestionIdx((prev) => (prev + 1 >= suggestionItems.length ? 0 : prev + 1));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setActiveSuggestionIdx((prev) => (prev <= 0 ? suggestionItems.length - 1 : prev - 1));
    }
  };

  const handleSearchSubmit = (e) => {
    e.preventDefault();
    if (showAutocomplete && activeSuggestionIdx >= 0 && suggestionItems[activeSuggestionIdx]) {
      handleSelectSuggestion(suggestionItems[activeSuggestionIdx]);
      return;
    }
    setSuggestionsOpen(false);
    setActiveSuggestionIdx(-1);
    setFilters((prev) => ({ ...prev, search: normalizedInput, page: 0 }));
  };

  const handleAddToCart = async (productId) => {
    setStatusMsg('');
    setErrorMsg('');
    try {
      await addToCart(productId, 1);
      setStatusMsg('Added 1 item to your cart.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Unable to add item to cart.').message);
    }
  };

  const handleAddToWishlist = async (productId) => {
    setStatusMsg('');
    setErrorMsg('');
    try {
      await addToWishlist(productId);
      setStatusMsg('Saved item to your wishlist.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Unable to save item to wishlist.').message);
    }
  };

  const handleToggleCompare = (product) => {
    const res = toggleCompareSelection(compareSelection, product);
    if (res.limitReached) {
      setErrorMsg(`You can compare up to ${MAX_COMPARE_ITEMS} products at a time.`);
      return;
    }
    setErrorMsg('');
    setCompareSelection(res.items);
    if (res.items.length < 2) {
      setComparisonData(null);
      setComparisonError('');
    }
  };

  const handleRunComparison = async () => {
    if (!canCompareProducts(compareSelection)) {
      return;
    }
    setComparisonLoading(true);
    setComparisonError('');
    try {
      const data = await compareProducts(compareSelection.map((item) => item.id));
      setComparisonData(data);
    } catch (err) {
      setComparisonError(extractApiError(err, 'Could not compare selected products.').message);
    } finally {
      setComparisonLoading(false);
    }
  };

  const handleClearComparison = () => {
    setCompareSelection([]);
    setComparisonData(null);
    setComparisonError('');
  };

  return (
    <div>
      <section className="hero">
        <h1>Fresh Harvests, Direct From Local Farms</h1>
        <p>
          Explore verified agricultural produce straight from approved farmers. Transparent farm origins, fair prices,
          and multi-farm doorstep delivery.
        </p>
        {!isAuthenticated && (
          <div style={{ display: 'flex', gap: '0.75rem', flexWrap: 'wrap', marginTop: '1rem' }}>
            <Link to="/register" className="btn btn-accent">
              Join AgriConnect
            </Link>
            <Link to="/login" className="btn btn-outline" style={{ background: '#ffffff' }}>
              Sign In
            </Link>
          </div>
        )}
      </section>

      <section className="card" style={{ marginBottom: '1.5rem' }}>
        <search>
          <form onSubmit={handleSearchSubmit} className="search-bar">
            <label htmlFor={searchInputId} className="visually-hidden">
              Search products
            </label>
            <div ref={searchBoxRef} className="search-combobox-wrap">
              <div className="search-input-wrap">
                <input
                  ref={searchInputRef}
                  id={searchInputId}
                  name="search"
                  type="text"
                  role="combobox"
                  aria-autocomplete="list"
                  aria-expanded={showAutocomplete}
                  aria-controls={showAutocomplete ? listboxId : undefined}
                  aria-activedescendant={
                    showAutocomplete && activeSuggestionIdx >= 0
                      ? `${listboxId}-opt-${activeSuggestionIdx}`
                      : undefined
                  }
                  autoComplete="off"
                  autoCorrect="off"
                  autoCapitalize="none"
                  spellCheck={false}
                  enterKeyHint="search"
                  maxLength={MAX_SEARCH_LENGTH}
                  className="form-input search-input-field"
                  placeholder="Search tomatoes, organic rice, fruits, honey..."
                  value={searchInput}
                  onChange={handleSearchChange}
                  onFocus={() => {
                    if (shouldReopenSuggestions(searchInput, suggestionsOpen)) setSuggestionsOpen(true);
                  }}
                  onClick={() => {
                    if (shouldReopenSuggestions(searchInput, suggestionsOpen)) setSuggestionsOpen(true);
                  }}
                  onKeyDown={handleSearchKeyDown}
                />
                {searchInput.length > 0 && (
                  <button
                    type="button"
                    className="search-clear-btn"
                    aria-label="Clear search"
                    onClick={handleClearSearch}
                  >
                    &times;
                  </button>
                )}
              </div>

              {showAutocomplete && (
                <ul
                  id={listboxId}
                  role="listbox"
                  aria-label="Product and category suggestions"
                  className="search-autocomplete"
                >
                  {suggestionsFetching ? (
                    <li className="search-suggestion-status" role="presentation">
                      Searching products...
                    </li>
                  ) : suggestionsError ? (
                    <li className="search-suggestion-status search-suggestion-error" role="presentation">
                      {suggestionsError}
                    </li>
                  ) : suggestionItems.length === 0 ? (
                    <li className="search-suggestion-empty" role="presentation">
                      No products found for &ldquo;{normalizedInput}&rdquo;.
                    </li>
                  ) : (
                    <>
                      {suggestionsData.fuzzyMatched && (
                        <li className="search-autocomplete-note" role="presentation">
                          Showing close matches for &ldquo;{suggestionsData.query || normalizedInput}&rdquo;
                        </li>
                      )}
                      {suggestionItems.map((entry, idx) => {
                        const active = idx === activeSuggestionIdx;
                        if (entry.kind === 'category') {
                          return (
                            <li
                              key={entry.key}
                              id={`${listboxId}-opt-${idx}`}
                              role="option"
                              aria-selected={active}
                              className={`search-suggestion-item ${active ? 'active' : ''}`}
                              onMouseDown={(e) => e.preventDefault()}
                              onClick={() => handleSelectSuggestion(entry)}
                            >
                              <span className="search-suggestion-thumb search-suggestion-placeholder" aria-hidden="true">
                                C
                              </span>
                              <span className="search-suggestion-meta">
                                <span className="search-suggestion-name">{entry.data.name}</span>
                                <span className="search-suggestion-sub">Filter catalogue by category</span>
                              </span>
                              <span className="search-suggestion-tag">Category</span>
                            </li>
                          );
                        }

                        const item = entry.data;
                        const imgSrc = resolveImageUrl(item.primaryImageUrl);
                        return (
                          <li
                            key={entry.key}
                            id={`${listboxId}-opt-${idx}`}
                            role="option"
                            aria-selected={active}
                            className={`search-suggestion-item ${active ? 'active' : ''}`}
                            onMouseDown={(e) => e.preventDefault()}
                            onClick={() => handleSelectSuggestion(entry)}
                          >
                            {imgSrc ? (
                              <img src={imgSrc} alt="" className="search-suggestion-thumb" />
                            ) : (
                              <span className="search-suggestion-thumb search-suggestion-placeholder" aria-hidden="true">
                                {(item.name || 'P').charAt(0).toUpperCase()}
                              </span>
                            )}
                            <span className="search-suggestion-meta">
                              <span className="search-suggestion-name">{item.name}</span>
                              <span className="search-suggestion-sub">
                                {item.categoryName} &middot; {formatCurrency(item.price)} / {item.unit}
                              </span>
                            </span>
                            {item.matchType === 'FUZZY' && (
                              <span className="search-suggestion-tag">Close match</span>
                            )}
                            <StatusBadge status={item.stockStatus} />
                          </li>
                        );
                      })}
                    </>
                  )}
                </ul>
              )}
            </div>

            <select
              aria-label="Farming type"
              className="form-select"
              style={{ width: 'auto' }}
              value={filters.farmingType}
              onChange={(e) => setFilters((prev) => ({ ...prev, farmingType: e.target.value, page: 0 }))}
            >
              <option value="">All Farming Types</option>
              <option value="ORGANIC">Organic</option>
              <option value="CONVENTIONAL">Conventional</option>
            </select>

            <select
              aria-label="Sort products"
              className="form-select"
              style={{ width: 'auto' }}
              value={`${filters.sortBy}:${filters.sortDir}`}
              onChange={(e) => {
                const [sortBy, sortDir] = e.target.value.split(':');
                setFilters((prev) => ({ ...prev, sortBy, sortDir, page: 0 }));
              }}
            >
              {CATALOG_SORT_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </select>

            <button type="submit" className="btn btn-primary">
              Search
            </button>
          </form>
        </search>

        <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.75rem', alignItems: 'center', marginBottom: '1rem' }}>
          <label style={{ fontSize: '0.88rem', fontWeight: 600 }}>
            Min Price:{' '}
            <input
              type="number"
              min="0"
              className="form-input"
              style={{ width: '100px', display: 'inline-block' }}
              value={filters.minPrice}
              onChange={(e) => setFilters((prev) => ({ ...prev, minPrice: e.target.value, page: 0 }))}
            />
          </label>
          <label style={{ fontSize: '0.88rem', fontWeight: 600 }}>
            Max Price:{' '}
            <input
              type="number"
              min="0"
              className="form-input"
              style={{ width: '100px', display: 'inline-block' }}
              value={filters.maxPrice}
              onChange={(e) => setFilters((prev) => ({ ...prev, maxPrice: e.target.value, page: 0 }))}
            />
          </label>
          <label style={{ fontSize: '0.88rem', fontWeight: 600 }}>
            Location:{' '}
            <input
              type="text"
              placeholder="City or state"
              className="form-input"
              style={{ width: '140px', display: 'inline-block' }}
              value={filters.location}
              onChange={(e) => setFilters((prev) => ({ ...prev, location: e.target.value, page: 0 }))}
            />
          </label>
          <label style={{ display: 'inline-flex', alignItems: 'center', gap: '0.4rem', fontSize: '0.9rem', fontWeight: 600 }}>
            <input
              type="checkbox"
              checked={filters.inStockOnly}
              onChange={(e) => setFilters((prev) => ({ ...prev, inStockOnly: e.target.checked, page: 0 }))}
            />
            In stock only
          </label>
        </div>

        <p className="smart-search-hint">
          Try natural phrases like &ldquo;organic vegetables under 200 rupees&rdquo; or filter by farm city/state.
        </p>

        <div className="chip-row" role="group" aria-label="Filter by category">
          <button
            type="button"
            className={`chip ${filters.categorySlug === '' ? 'active' : ''}`}
            onClick={() => applyCategoryFilter('')}
          >
            All Categories
          </button>
          {categories.map((cat) => (
            <button
              key={cat.id}
              type="button"
              className={`chip ${filters.categorySlug === cat.slug ? 'active' : ''}`}
              onClick={() => applyCategoryFilter(cat.slug)}
            >
              {cat.name}
            </button>
          ))}
        </div>
      </section>

      {statusMsg && (
        <div className="alert alert-success" role="status" aria-live="polite">
          {statusMsg}
        </div>
      )}
      {errorMsg && (
        <div className="alert alert-error" role="alert">
          {errorMsg}
        </div>
      )}

      <div className="visually-hidden" aria-live="polite" aria-atomic="true">
        {!loading && !searchPending && !errorMsg
          ? productsPage.content.length === 0
            ? 'No products found.'
            : `${productsPage.totalElements} product${productsPage.totalElements === 1 ? '' : 's'} shown.`
          : ''}
      </div>

      {compareSelection.length > 0 && (
        <section className="card compare-tray" aria-label="Product comparison selection">
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.5rem', alignItems: 'center' }}>
            <strong>Compare ({compareSelection.length}/{MAX_COMPARE_ITEMS}):</strong>
            {compareSelection.map((item) => (
              <span key={item.id} className="badge badge-neutral">
                {item.name}
              </span>
            ))}
          </div>
          <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
            <button
              type="button"
              className="btn btn-primary btn-sm"
              disabled={!canCompareProducts(compareSelection) || comparisonLoading}
              onClick={handleRunComparison}
            >
              {comparisonLoading ? 'Comparing...' : 'Compare Now'}
            </button>
            <button type="button" className="btn btn-outline btn-sm" onClick={handleClearComparison}>
              Clear
            </button>
          </div>
        </section>
      )}

      <ProductComparisonPanel
        comparison={comparisonData}
        loading={comparisonLoading}
        errorMsg={comparisonError}
        isConsumer={isConsumer}
        onAddToCart={handleAddToCart}
        onClose={() => {
          setComparisonData(null);
          setComparisonError('');
        }}
      />

      {loading ? (
        <p role="status">Loading fresh produce...</p>
      ) : productsPage.content.length === 0 ? (
        <div className="card" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem' }}>
          <p style={{ margin: 0, fontWeight: 600 }}>
            No products found{filters.search ? ` matching "${filters.search}"` : ''}.
          </p>
          {hasActiveCatalogFilters(filters) && (
            <button type="button" className="btn btn-outline btn-sm" onClick={handleResetAllFilters}>
              Clear search &amp; filters
            </button>
          )}
        </div>
      ) : (
        <>
          <div className="grid-4">
            {productsPage.content.map((product) => (
              <ProductCard
                key={product.id}
                product={product}
                isConsumer={isConsumer}
                onAddToCart={handleAddToCart}
                onAddToWishlist={handleAddToWishlist}
                selectedForCompare={compareSelection.some((item) => String(item.id) === String(product.id))}
                onToggleCompare={handleToggleCompare}
              />
            ))}
          </div>

          {productsPage.totalPages > 1 && (
            <div className="pagination-row">
              <button
                type="button"
                className="btn btn-outline btn-sm"
                disabled={filters.page === 0}
                onClick={() => setFilters((prev) => ({ ...prev, page: prev.page - 1 }))}
              >
                Previous
              </button>
              <span style={{ fontSize: '0.9rem', fontWeight: 600 }}>
                Page {productsPage.page + 1} of {productsPage.totalPages} ({productsPage.totalElements} items)
              </span>
              <button
                type="button"
                className="btn btn-outline btn-sm"
                disabled={filters.page + 1 >= productsPage.totalPages}
                onClick={() => setFilters((prev) => ({ ...prev, page: prev.page + 1 }))}
              >
                Next
              </button>
            </div>
          )}
        </>
      )}

      {isConsumer && (
        <ProductDiscoveryShelf
          headingId="home-recommended-heading"
          title="Recommended for You"
          subtitle="Tailored from your farming preferences and saved marketplace picks."
          headerAction={
            <Link to="/consumer/assistant" className="btn btn-outline btn-sm">
              Shopping Preferences
            </Link>
          }
          items={recommendedItems}
          loading={recommendedLoading}
          loadingText="Loading personalized picks..."
          errorMsg={recommendedError}
          hideOnError={true}
          emptyText="Explore and save farm produce or set your preferences in Shopping Assistant to see personalized picks."
          isConsumer={isConsumer}
          onAddToCart={handleAddToCart}
          onAddToWishlist={handleAddToWishlist}
        />
      )}

      <ProductDiscoveryShelf
        headingId="home-trending-heading"
        title="Popular in Marketplace"
        subtitle={
          trendingData.popularitySignalsActive
            ? 'Top seasonal picks favored across AgriConnect shoppers.'
            : 'Freshly verified seasonal produce from approved farms.'
        }
        items={trendingData.products}
        loading={trendingLoading}
        loadingText="Loading popular produce..."
        errorMsg={trendingError}
        hideWhenEmpty={true}
        hideOnError={true}
        isConsumer={isConsumer}
        onAddToCart={handleAddToCart}
        onAddToWishlist={handleAddToWishlist}
      />
    </div>
  );
}
