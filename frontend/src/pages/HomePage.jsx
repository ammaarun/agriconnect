import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient, { extractApiError } from '../api/client';
import { useAuth } from '../context/AuthContext';
import { useCart } from '../context/CartContext';
import ProductCard from '../components/ProductCard';

export default function HomePage() {
  const { user, isAuthenticated } = useAuth();
  const { addToCart, addToWishlist } = useCart();
  const isConsumer = isAuthenticated && user?.role === 'CONSUMER';

  const [categories, setCategories] = useState([]);
  const [productsPage, setProductsPage] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [loading, setLoading] = useState(true);
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');

  const [searchInput, setSearchInput] = useState('');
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

  useEffect(() => {
    apiClient
      .get('/categories')
      .then((res) => setCategories(res.data || []))
      .catch(() => setCategories([]));
  }, []);

  const fetchProducts = useCallback(async () => {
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

      const { data } = await apiClient.get('/products', { params });
      setProductsPage(data);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not load products.').message);
    } finally {
      setLoading(false);
    }
  }, [filters]);

  useEffect(() => {
    fetchProducts();
  }, [fetchProducts]);

  const handleSearchSubmit = (e) => {
    e.preventDefault();
    setFilters((prev) => ({ ...prev, search: searchInput.trim(), page: 0 }));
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
            <label htmlFor="catalog-search" className="visually-hidden">
              Search products
            </label>
            <input
              id="catalog-search"
              type="search"
              className="form-input"
              placeholder="Search tomatoes, organic rice, honey, dairy..."
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
            />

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

      {loading ? (
        <p role="status">Loading fresh produce...</p>
      ) : productsPage.content.length === 0 ? (
        <div className="card">
          <p style={{ margin: 0 }}>No approved products match your current filters.</p>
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
