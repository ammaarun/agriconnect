import { useCallback, useEffect, useId, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import apiClient, { extractApiError, formatCurrency, resolveImageUrl } from '../api/client';
import { useAuth } from '../context/AuthContext';
import { useCart } from '../context/CartContext';
import ProductCard from '../components/ProductCard';
import StatusBadge from '../components/StatusBadge';
import {
  getAutocompleteSuggestions,
  hasActiveCatalogFilters,
  isRequestCanceled,
  MAX_SEARCH_LENGTH,
  normalizeSearchQuery,
  SEARCH_DEBOUNCE_MS,
} from '../utils/productSearch';

export default function HomePage() {
  const { user, isAuthenticated } = useAuth();
  const { addToCart, addToWishlist } = useCart();
  const navigate = useNavigate();
  const isConsumer = isAuthenticated && user?.role === 'CONSUMER';

  const searchInputId = useId();
  const listboxId = useId();
  const searchBoxRef = useRef(null);
  const searchInputRef = useRef(null);

  const [categories, setCategories] = useState([]);
  const [productsPage, setProductsPage] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [loading, setLoading] = useState(true);
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');

  const [searchInput, setSearchInput] = useState('');
  const [suggestionsOpen, setSuggestionsOpen] = useState(false);
  const [activeSuggestionIdx, setActiveSuggestionIdx] = useState(-1);
  const [filters, setFilters] = useState({
    search: '',
    categorySlug: '',
    minPrice: '',
    maxPrice: '',
    farmingType: '',
    inStockOnly: false,
    sortBy: 'createdAt',
    sortDir: 'desc',
    page: 0,
  });

  const normalizedInput = normalizeSearchQuery(searchInput);
  const searchPending = normalizedInput !== filters.search;
  const suggestions = normalizedInput ? getAutocompleteSuggestions(productsPage.content) : [];
  const showAutocomplete = suggestionsOpen && normalizedInput.length > 0;

  useEffect(() => {
    apiClient
      .get('/categories')
      .then((res) => setCategories(res.data || []))
      .catch(() => setCategories([]));
  }, []);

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

  const handleSearchChange = (e) => {
    const nextValue = e.target.value;
    setSearchInput(nextValue);
    setActiveSuggestionIdx(-1);
    setSuggestionsOpen(normalizeSearchQuery(nextValue).length > 0);
  };

  const handleClearSearch = () => {
    setSearchInput('');
    setActiveSuggestionIdx(-1);
    setSuggestionsOpen(false);
    setFilters((prev) => ({ ...prev, search: '', page: 0 }));
    searchInputRef.current?.focus();
  };

  const handleResetAllFilters = () => {
    setSearchInput('');
    setActiveSuggestionIdx(-1);
    setSuggestionsOpen(false);
    setFilters((prev) => ({
      ...prev,
      search: '',
      categorySlug: '',
      minPrice: '',
      maxPrice: '',
      farmingType: '',
      inStockOnly: false,
      page: 0,
    }));
  };

  const handleSelectSuggestion = (product) => {
    setSuggestionsOpen(false);
    setActiveSuggestionIdx(-1);
    navigate(`/products/${product.id}`);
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
    if (!showAutocomplete || suggestions.length === 0) {
      return;
    }
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setActiveSuggestionIdx((prev) => (prev + 1 >= suggestions.length ? 0 : prev + 1));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setActiveSuggestionIdx((prev) => (prev <= 0 ? suggestions.length - 1 : prev - 1));
    }
  };

  const handleSearchSubmit = (e) => {
    e.preventDefault();
    if (showAutocomplete && activeSuggestionIdx >= 0 && suggestions[activeSuggestionIdx]) {
      handleSelectSuggestion(suggestions[activeSuggestionIdx]);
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
                    if (normalizedInput.length > 0) setSuggestionsOpen(true);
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
                  aria-label="Product suggestions"
                  className="search-autocomplete"
                >
                  {loading || searchPending ? (
                    <li className="search-suggestion-status" role="presentation">
                      Searching products...
                    </li>
                  ) : errorMsg ? (
                    <li className="search-suggestion-status search-suggestion-error" role="presentation">
                      {errorMsg}
                    </li>
                  ) : suggestions.length === 0 ? (
                    <li className="search-suggestion-empty" role="presentation">
                      No products found for &ldquo;{normalizedInput}&rdquo;.
                    </li>
                  ) : (
                    suggestions.map((item, idx) => {
                      const imgSrc = resolveImageUrl(item.primaryImageUrl);
                      const active = idx === activeSuggestionIdx;
                      return (
                        <li
                          key={item.id}
                          id={`${listboxId}-opt-${idx}`}
                          role="option"
                          aria-selected={active}
                          className={`search-suggestion-item ${active ? 'active' : ''}`}
                          onMouseDown={(e) => e.preventDefault()}
                          onClick={() => handleSelectSuggestion(item)}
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
                          <StatusBadge status={item.stockStatus} />
                        </li>
                      );
                    })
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
              <option value="createdAt:desc">Newest Arrivals</option>
              <option value="price:asc">Price: Low to High</option>
              <option value="price:desc">Price: High to Low</option>
              <option value="name:asc">Name: A to Z</option>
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
          <label style={{ display: 'inline-flex', alignItems: 'center', gap: '0.4rem', fontSize: '0.9rem', fontWeight: 600 }}>
            <input
              type="checkbox"
              checked={filters.inStockOnly}
              onChange={(e) => setFilters((prev) => ({ ...prev, inStockOnly: e.target.checked, page: 0 }))}
            />
            In stock only
          </label>
        </div>

        <div className="chip-row" role="group" aria-label="Filter by category">
          <button
            type="button"
            className={`chip ${filters.categorySlug === '' ? 'active' : ''}`}
            onClick={() => setFilters((prev) => ({ ...prev, categorySlug: '', page: 0 }))}
          >
            All Categories
          </button>
          {categories.map((cat) => (
            <button
              key={cat.id}
              type="button"
              className={`chip ${filters.categorySlug === cat.slug ? 'active' : ''}`}
              onClick={() => setFilters((prev) => ({ ...prev, categorySlug: cat.slug, page: 0 }))}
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
    </div>
  );
}
