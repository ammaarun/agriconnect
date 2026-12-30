import { Link } from 'react-router-dom';
import { formatCurrency, resolveImageUrl } from '../api/client';
import { normalizeRecommendationMetadata } from '../utils/productSearch';
import StatusBadge from './StatusBadge';

export default function ProductCard({
  product,
  onAddToCart,
  onAddToWishlist,
  isConsumer,
  recommendationReason = null,
  recommendationBadge = null,
  selectedForCompare = false,
  onToggleCompare = null,
}) {
  const imageSrc = resolveImageUrl(product.primaryImageUrl);
  const purchasable = product.stockStatus !== 'OUT_OF_STOCK';
  const { reason, badge } = normalizeRecommendationMetadata({
    reason: recommendationReason,
    badge: recommendationBadge,
  });

  return (
    <article className="product-card">
      <Link to={`/products/${product.id}`} style={{ textDecoration: 'none' }}>
        {imageSrc ? (
          <img className="product-thumb" src={imageSrc} alt={product.name} loading="lazy" />
        ) : (
          <div className="product-placeholder">{product.categoryName || 'Fresh Produce'}</div>
        )}
      </Link>

      <div className="product-body">
        <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem', flexWrap: 'wrap' }}>
          <span className="badge badge-neutral">{product.categoryName}</span>
          <StatusBadge status={product.stockStatus} />
        </div>

        <h3 style={{ marginBlock: '0.25rem 0', fontSize: '1.05rem' }}>
          <Link to={`/products/${product.id}`} style={{ textDecoration: 'none', color: 'inherit' }}>
            {product.name}
          </Link>
        </h3>

        <p style={{ margin: 0, fontSize: '0.84rem', color: 'var(--color-text-muted)' }}>
          {product.farmName} &middot; {product.farmerCity}, {product.farmerState}
        </p>

        {(product.organicVerified || badge) && (
          <div style={{ display: 'flex', gap: '0.4rem', flexWrap: 'wrap', marginTop: '0.2rem' }}>
            {product.organicVerified && <span className="badge badge-green">Organic Verified</span>}
            {badge && <span className="badge badge-blue">{badge}</span>}
          </div>
        )}

        {reason && <p className="product-reason">{reason}</p>}

        <div style={{ marginTop: 'auto', paddingTop: '0.5rem' }}>
          <div className="product-price">
            {formatCurrency(product.price)}{' '}
            <span style={{ fontSize: '0.8rem', fontWeight: 500, color: 'var(--color-text-muted)' }}>
              / {product.unit}
            </span>
          </div>

          <div style={{ display: 'flex', gap: '0.45rem', marginTop: '0.65rem', flexWrap: 'wrap' }}>
            <Link to={`/products/${product.id}`} className="btn btn-outline btn-sm" style={{ flex: 1 }}>
              View
            </Link>
            {onToggleCompare && (
              <button
                type="button"
                className={`btn btn-sm ${selectedForCompare ? 'btn-accent' : 'btn-outline'}`}
                aria-pressed={selectedForCompare}
                aria-label={`${selectedForCompare ? 'Remove' : 'Add'} ${product.name} ${selectedForCompare ? 'from' : 'to'} comparison`}
                onClick={() => onToggleCompare(product)}
              >
                {selectedForCompare ? 'Compared' : 'Compare'}
              </button>
            )}
            {isConsumer && (
              <>
                <button
                  type="button"
                  className="btn btn-primary btn-sm"
                  disabled={!purchasable}
                  onClick={() => onAddToCart(product.id)}
                >
                  + Cart
                </button>
                <button
                  type="button"
                  className="btn btn-ghost btn-sm"
                  aria-label={`Save ${product.name} to wishlist`}
                  onClick={() => onAddToWishlist(product.id)}
                >
                  Save
                </button>
              </>
            )}
          </div>
        </div>
      </div>
    </article>
  );
}
