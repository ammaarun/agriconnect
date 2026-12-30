import { Link } from 'react-router-dom';
import { formatCurrency, resolveImageUrl } from '../api/client';
import StatusBadge from './StatusBadge';

export default function ProductComparisonPanel({
  comparison,
  loading,
  errorMsg,
  isConsumer,
  onAddToCart,
  onClose,
}) {
  if (!loading && !errorMsg && !comparison) {
    return null;
  }

  const items = Array.isArray(comparison?.items) ? comparison.items : [];

  return (
    <section
      className="card form-stack compare-panel"
      aria-labelledby="product-comparison-heading"
      style={{ marginBottom: '1.5rem' }}
    >
      <div className="card-header" style={{ flexWrap: 'wrap', gap: '0.65rem' }}>
        <div>
          <h2 id="product-comparison-heading" style={{ margin: 0 }}>
            Product Comparison ({items.length})
          </h2>
          {comparison?.comparisonNote && (
            <p style={{ margin: '0.25rem 0 0', fontSize: '0.88rem', color: 'var(--color-text-muted)' }}>
              {comparison.comparisonNote}
            </p>
          )}
        </div>
        {onClose && (
          <button type="button" className="btn btn-outline btn-sm" onClick={onClose}>
            Close Comparison
          </button>
        )}
      </div>

      {loading && <p role="status" style={{ margin: 0 }}>Comparing verified farm listings...</p>}
      {errorMsg && <div className="alert alert-error" role="alert" style={{ margin: 0 }}>{errorMsg}</div>}

      {items.length > 0 && (
        <div className="compare-grid">
          {items.map((item) => {
            const thumb = resolveImageUrl(item.primaryImageUrl);
            const isLowest = comparison.lowestPriceProductId && String(comparison.lowestPriceProductId) === String(item.id);
            const inStock = item.stockStatus !== 'OUT_OF_STOCK';
            return (
              <article key={item.id} className="card compare-item-card form-stack" style={{ padding: '0.9rem', gap: '0.55rem' }}>
                <div style={{ display: 'flex', gap: '0.65rem', alignItems: 'center' }}>
                  {thumb ? (
                    <img
                      src={thumb}
                      alt={item.name}
                      style={{ width: '56px', height: '56px', objectFit: 'cover', borderRadius: 'var(--radius-sm)', flexShrink: 0 }}
                    />
                  ) : (
                    <div
                      className="product-placeholder"
                      style={{ width: '56px', height: '56px', fontSize: '0.7rem', flexShrink: 0, borderRadius: 'var(--radius-sm)' }}
                    >
                      {item.categoryName}
                    </div>
                  )}
                  <div style={{ minWidth: 0 }}>
                    <Link to={`/products/${item.id}`} style={{ fontWeight: 700, textDecoration: 'none', color: 'inherit' }}>
                      {item.name}
                    </Link>
                    <div style={{ fontSize: '0.8rem', color: 'var(--color-text-muted)' }}>
                      {item.categoryName}
                    </div>
                  </div>
                </div>

                <div style={{ display: 'flex', gap: '0.35rem', flexWrap: 'wrap' }}>
                  <StatusBadge status={item.stockStatus} />
                  {isLowest && <span className="badge badge-orange">Lowest Listed Price</span>}
                  {item.organicVerified && <span className="badge badge-green">Organic Verified</span>}
                </div>

                <dl className="compare-facts-list">
                  <div>
                    <dt>Price</dt>
                    <dd><strong>{formatCurrency(item.price)}</strong> / {item.unit}</dd>
                  </div>
                  {item.normalizedRateLabel && (
                    <div>
                      <dt>Normalized</dt>
                      <dd>{item.normalizedRateLabel}</dd>
                    </div>
                  )}
                  <div>
                    <dt>Stock</dt>
                    <dd>{item.availableQuantity} {item.unit}</dd>
                  </div>
                  <div>
                    <dt>Farming</dt>
                    <dd>{item.farmingType}</dd>
                  </div>
                  <div>
                    <dt>Farm</dt>
                    <dd>{item.farmName} ({item.farmerCity}, {item.farmerState})</dd>
                  </div>
                  {item.harvestDate && (
                    <div>
                      <dt>Harvest</dt>
                      <dd>{item.harvestDate}</dd>
                    </div>
                  )}
                  {item.expiryDate && (
                    <div>
                      <dt>Best Before</dt>
                      <dd>{item.expiryDate}</dd>
                    </div>
                  )}
                </dl>

                <div style={{ display: 'flex', gap: '0.45rem', flexWrap: 'wrap', marginTop: 'auto' }}>
                  <Link to={`/products/${item.id}`} className="btn btn-outline btn-sm" style={{ flex: 1 }}>
                    Details
                  </Link>
                  {isConsumer && (
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      disabled={!inStock}
                      onClick={() => onAddToCart && onAddToCart(item.id)}
                    >
                      + Cart
                    </button>
                  )}
                </div>
              </article>
            );
          })}
        </div>
      )}
    </section>
  );
}
