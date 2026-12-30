import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import apiClient, { extractApiError, formatCurrency, formatDateTime, resolveImageUrl } from '../api/client';
import {
  canFetchConsumerRecommendations,
  getProductAlternatives,
  getRelatedProducts,
} from '../api/productDiscovery';
import { useAuth } from '../context/AuthContext';
import { useCart } from '../context/CartContext';
import ProductDiscoveryShelf from '../components/ProductDiscoveryShelf';
import StatusBadge from '../components/StatusBadge';
import { isRequestCanceled } from '../utils/productSearch';
import { recordRecentProduct } from '../utils/recentProducts';

export default function ProductDetailPage() {
  const { id } = useParams();
  const { user, isAuthenticated } = useAuth();
  const { addToCart, addToWishlist } = useCart();
  const isConsumer = canFetchConsumerRecommendations(user, isAuthenticated);

  const [product, setProduct] = useState(null);
  const [reviewsData, setReviewsData] = useState(null);
  const [relatedItems, setRelatedItems] = useState([]);
  const [relatedLoading, setRelatedLoading] = useState(true);
  const [relatedError, setRelatedError] = useState('');
  const [alternativeItems, setAlternativeItems] = useState([]);
  const [alternativesLoading, setAlternativesLoading] = useState(false);
  const [activeImage, setActiveImage] = useState('');
  const [quantity, setQuantity] = useState('1');
  const [loading, setLoading] = useState(true);
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setProduct(null);
    setErrorMsg('');
    Promise.all([
      apiClient.get(`/products/${id}`, { signal: controller.signal }),
      apiClient.get(`/products/${id}/reviews`, { params: { page: 0, size: 10 }, signal: controller.signal }),
    ])
      .then(([prodRes, revRes]) => {
        const prod = prodRes.data;
        setProduct(prod);
        setReviewsData(revRes.data);
        const primary = prod.images?.find((img) => img.primary) || prod.images?.[0];
        setActiveImage(primary ? resolveImageUrl(primary.imageUrl) : '');
      })
      .catch((err) => {
        if (!isRequestCanceled(err)) {
          setErrorMsg(extractApiError(err, 'Product not found.').message);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoading(false);
        }
      });
    return () => controller.abort();
  }, [id]);

  useEffect(() => {
    if (product?.id) {
      recordRecentProduct(product, user?.id);
    }
  }, [product, user?.id]);

  useEffect(() => {
    const controller = new AbortController();
    setRelatedItems([]);
    setRelatedLoading(true);
    setRelatedError('');

    getRelatedProducts(id, 4, { signal: controller.signal })
      .then((items) => setRelatedItems(items))
      .catch((err) => {
        if (!isRequestCanceled(err)) {
          setRelatedError(extractApiError(err, 'Could not load related produce.').message);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setRelatedLoading(false);
        }
      });

    return () => controller.abort();
  }, [id]);

  useEffect(() => {
    if (!product?.id || product.stockStatus !== 'OUT_OF_STOCK') {
      setAlternativeItems([]);
      setAlternativesLoading(false);
      return undefined;
    }
    const controller = new AbortController();
    setAlternativesLoading(true);
    getProductAlternatives(product.id, 4, { signal: controller.signal })
      .then((items) => setAlternativeItems(items))
      .catch((err) => {
        if (!isRequestCanceled(err)) {
          setAlternativeItems([]);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setAlternativesLoading(false);
        }
      });
    return () => controller.abort();
  }, [product]);

  const handleAddToCart = async (e) => {
    e.preventDefault();
    setStatusMsg('');
    setErrorMsg('');
    try {
      await addToCart(product.id, Number(quantity) || 1);
      setStatusMsg('Added product to your cart.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not add product to cart.').message);
    }
  };

  const handleSaveWishlist = async () => {
    setStatusMsg('');
    setErrorMsg('');
    try {
      await addToWishlist(product.id);
      setStatusMsg('Saved product to your wishlist.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not save product to wishlist.').message);
    }
  };

  const handleQuickAddToCart = async (targetProductId) => {
    setStatusMsg('');
    setErrorMsg('');
    try {
      await addToCart(targetProductId, 1);
      setStatusMsg('Added 1 item to your cart.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not add product to cart.').message);
    }
  };

  const handleQuickSaveWishlist = async (targetProductId) => {
    setStatusMsg('');
    setErrorMsg('');
    try {
      await addToWishlist(targetProductId);
      setStatusMsg('Saved product to your wishlist.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not save product to wishlist.').message);
    }
  };

  if (loading) return <p role="status">Loading product details...</p>;
  if (!product) return <div className="alert alert-error">{errorMsg || 'Product not available.'}</div>;

  const purchasable = product.stockStatus !== 'OUT_OF_STOCK';

  return (
    <div className="form-stack" style={{ gap: '1.5rem' }}>
      <div>
        <Link to="/" className="btn btn-ghost btn-sm">
          &larr; Back to Marketplace
        </Link>
      </div>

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

      <div className="grid-2 card">
        <div>
          {activeImage ? (
            <img
              src={activeImage}
              alt={product.name}
              style={{ width: '100%', aspectRatio: '4 / 3', objectFit: 'cover', borderRadius: 'var(--radius-md)' }}
            />
          ) : (
            <div className="product-placeholder" style={{ borderRadius: 'var(--radius-md)' }}>
              {product.category?.name || 'Farm Produce'}
            </div>
          )}

          {product.images?.length > 1 && (
            <div style={{ display: 'flex', gap: '0.5rem', marginTop: '0.75rem', flexWrap: 'wrap' }}>
              {product.images.map((img) => {
                const url = resolveImageUrl(img.imageUrl);
                return (
                  <button
                    key={img.id}
                    type="button"
                    onClick={() => setActiveImage(url)}
                    style={{
                      padding: 0,
                      border: activeImage === url ? '2px solid var(--color-green-700)' : '1px solid var(--color-border)',
                      borderRadius: 'var(--radius-sm)',
                      overflow: 'hidden',
                      cursor: 'pointer',
                    }}
                  >
                    <img src={url} alt={product.name} style={{ width: '72px', height: '56px', objectFit: 'cover' }} />
                  </button>
                );
              })}
            </div>
          )}
        </div>

        <div className="form-stack">
          <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
            <span className="badge badge-neutral">{product.category?.name}</span>
            <StatusBadge status={product.stockStatus} />
            {product.organicVerified && <span className="badge badge-green">Organic Verified</span>}
            {product.farmingType && <span className="badge badge-blue">{product.farmingType}</span>}
          </div>

          <h1 style={{ marginBottom: 0 }}>{product.name}</h1>

          <div className="product-price" style={{ fontSize: '1.5rem' }}>
            {formatCurrency(product.price)}{' '}
            <span style={{ fontSize: '0.92rem', color: 'var(--color-text-muted)', fontWeight: 500 }}>
              / {product.unit}
            </span>
          </div>

          <p style={{ margin: 0 }}>{product.description || 'Fresh farm-sourced agricultural produce.'}</p>

          <dl style={{ display: 'grid', gridTemplateColumns: 'auto 1fr', gap: '0.35rem 1rem', margin: 0, fontSize: '0.9rem' }}>
            <dt style={{ fontWeight: 700 }}>Available Stock</dt>
            <dd style={{ margin: 0 }}>{product.availableQuantity} {product.unit}</dd>
            <dt style={{ fontWeight: 700 }}>Farm</dt>
            <dd style={{ margin: 0 }}>
              {product.farmer?.farmName} ({product.farmer?.city}, {product.farmer?.state})
            </dd>
            <dt style={{ fontWeight: 700 }}>Grower</dt>
            <dd style={{ margin: 0 }}>{product.farmer?.farmerName}</dd>
            {product.harvestDate && (
              <>
                <dt style={{ fontWeight: 700 }}>Harvest Date</dt>
                <dd style={{ margin: 0 }}>{product.harvestDate}</dd>
              </>
            )}
            {product.expiryDate && (
              <>
                <dt style={{ fontWeight: 700 }}>Best Before</dt>
                <dd style={{ margin: 0 }}>{product.expiryDate}</dd>
              </>
            )}
          </dl>

          {isConsumer ? (
            <form onSubmit={handleAddToCart} style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap', alignItems: 'flex-end' }}>
              <label style={{ display: 'flex', flexDirection: 'column', gap: '0.25rem', fontSize: '0.85rem', fontWeight: 600 }}>
                Quantity ({product.unit})
                <input
                  type="number"
                  min="0.01"
                  step="0.01"
                  max={product.availableQuantity}
                  className="form-input"
                  style={{ width: '110px' }}
                  value={quantity}
                  onChange={(e) => setQuantity(e.target.value)}
                />
              </label>
              <button type="submit" className="btn btn-primary" disabled={!purchasable}>
                {purchasable ? 'Add to Cart' : 'Out of Stock'}
              </button>
              <button type="button" className="btn btn-outline" onClick={handleSaveWishlist}>
                Save to Wishlist
              </button>
            </form>
          ) : !isAuthenticated ? (
            <Link to="/login" className="btn btn-primary" style={{ alignSelf: 'flex-start' }}>
              Sign In as Consumer to Order
            </Link>
          ) : null}
        </div>
      </div>

      {product.stockStatus === 'OUT_OF_STOCK' && (
        <ProductDiscoveryShelf
          headingId="alternatives-products-heading"
          title="In-Stock Alternatives"
          subtitle="This harvest is currently out of stock. Explore similar in-stock produce from verified farms."
          items={alternativeItems}
          loading={alternativesLoading}
          loadingText="Finding in-stock alternatives..."
          emptyText="No in-stock substitutes found in this category right now."
          isConsumer={isConsumer}
          onAddToCart={handleQuickAddToCart}
          onAddToWishlist={handleQuickSaveWishlist}
        />
      )}

      <section className="card">
        <div className="card-header">
          <div>
            <h2 style={{ marginBottom: '0.2rem' }}>Customer Reviews</h2>
            <p style={{ margin: 0, color: 'var(--color-text-muted)', fontSize: '0.9rem' }}>
              {reviewsData?.totalReviews > 0
                ? `Average rating: ${Number(reviewsData.averageRating).toFixed(1)} / 5 (${reviewsData.totalReviews} reviews)`
                : 'No customer reviews yet for this product.'}
            </p>
          </div>
        </div>

        {reviewsData?.reviews?.content?.length > 0 && (
          <div className="form-stack">
            {reviewsData.reviews.content.map((rev) => (
              <div key={rev.id} style={{ paddingTop: '0.75rem', borderTop: '1px solid var(--color-border)' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.5rem' }}>
                  <strong>{rev.reviewerName}</strong>
                  <span className="badge badge-orange">Rating: {rev.rating} / 5</span>
                </div>
                {rev.comment && <p style={{ marginBlock: '0.35rem' }}>{rev.comment}</p>}
                <small style={{ color: 'var(--color-text-muted)' }}>{formatDateTime(rev.createdAt)}</small>
              </div>
            ))}
          </div>
        )}
      </section>

      <ProductDiscoveryShelf
        headingId="related-products-heading"
        title="Related & Alternative Produce"
        subtitle="Similar harvests and alternative farms you might also consider."
        items={relatedItems}
        loading={relatedLoading}
        loadingText="Loading related produce..."
        errorMsg={relatedError}
        hideWhenEmpty={true}
        hideOnError={true}
        isConsumer={isConsumer}
        onAddToCart={handleQuickAddToCart}
        onAddToWishlist={handleQuickSaveWishlist}
      />
    </div>
  );
}
