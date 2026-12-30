import { Link } from 'react-router-dom';
import { formatCurrency, resolveImageUrl } from '../api/client';
import StatusBadge from './StatusBadge';

export default function ConsumerIntelligenceSection({
  overview,
  loading,
  errorMsg,
  recentProducts = [],
  onAddToCart,
}) {
  if (loading) {
    return (
      <section className="card" aria-labelledby="consumer-intelligence-heading">
        <h2 id="consumer-intelligence-heading" style={{ marginTop: 0 }}>
          Shopping Intelligence
        </h2>
        <p role="status" style={{ margin: 0, color: 'var(--color-text-muted)' }}>
          Analyzing your recent shopping patterns...
        </p>
      </section>
    );
  }

  if (errorMsg) {
    return (
      <section className="card" aria-labelledby="consumer-intelligence-heading">
        <h2 id="consumer-intelligence-heading" style={{ marginTop: 0 }}>
          Shopping Intelligence
        </h2>
        <div className="alert alert-error" role="alert" style={{ marginBottom: 0 }}>
          {errorMsg}
        </div>
      </section>
    );
  }

  if (!overview) return null;

  const frequentCategories = Array.isArray(overview.frequentCategories) ? overview.frequentCategories : [];
  const frequentProducts = Array.isArray(overview.frequentProducts) ? overview.frequentProducts : [];
  const savedPreferences = Array.isArray(overview.savedPreferencesSummary) ? overview.savedPreferencesSummary : [];

  return (
    <section className="card form-stack" aria-labelledby="consumer-intelligence-heading" style={{ gap: '1.1rem' }}>
      <div className="card-header" style={{ flexWrap: 'wrap', gap: '0.75rem' }}>
        <div>
          <h2 id="consumer-intelligence-heading" style={{ margin: 0 }}>
            Shopping Intelligence
          </h2>
          <p style={{ margin: '0.25rem 0 0', color: 'var(--color-text-muted)', fontSize: '0.92rem' }}>
            {overview.activitySummary}
          </p>
        </div>
        <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
          <Link to="/consumer/assistant" className="btn btn-outline btn-sm">
            AI Shopping Assistant
          </Link>
          <Link to="/" className="btn btn-ghost btn-sm">
            Smart Search
          </Link>
        </div>
      </div>

      {overview.emptyStateMessage && (
        <div className="alert alert-info" style={{ margin: 0 }}>
          {overview.emptyStateMessage}
        </div>
      )}

      {savedPreferences.length > 0 && (
        <div>
          <div style={{ fontSize: '0.85rem', fontWeight: 700, marginBottom: '0.4rem', color: 'var(--color-green-900)' }}>
            Active Personal Preferences
          </div>
          <div style={{ display: 'flex', gap: '0.45rem', flexWrap: 'wrap' }}>
            {savedPreferences.map((pref) => (
              <span key={pref} className="badge badge-green">
                {pref}
              </span>
            ))}
          </div>
        </div>
      )}

      {frequentCategories.length > 0 && (
        <div>
          <h3 style={{ margin: '0 0 0.55rem', fontSize: '1rem' }}>Frequently Purchased Categories</h3>
          <div className="grid-3">
            {frequentCategories.map((cat) => (
              <Link
                key={cat.categoryId || cat.categoryName}
                to={`/?category=${encodeURIComponent(cat.categorySlug || '')}`}
                className="card"
                style={{ textDecoration: 'none', color: 'inherit', padding: '0.85rem' }}
              >
                <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem', alignItems: 'center' }}>
                  <strong>{cat.categoryName}</strong>
                  <span className="badge badge-neutral">{cat.orderCount} order{cat.orderCount === 1 ? '' : 's'}</span>
                </div>
                <div style={{ marginTop: '0.35rem', fontSize: '0.85rem', color: 'var(--color-text-muted)' }}>
                  Total spent: {formatCurrency(cat.totalSpent)}
                </div>
              </Link>
            ))}
          </div>
        </div>
      )}

      {frequentProducts.length > 0 && (
        <div>
          <h3 style={{ margin: '0 0 0.55rem', fontSize: '1rem' }}>Frequently Ordered Produce (Quick Reorder)</h3>
          <div className="grid-3">
            {frequentProducts.map((item) => (
              <article key={item.productId} className="card form-stack" style={{ padding: '0.85rem', gap: '0.55rem' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem', alignItems: 'flex-start' }}>
                  <div>
                    <strong>{item.productName}</strong>
                    <div style={{ fontSize: '0.82rem', color: 'var(--color-text-muted)' }}>
                      {item.categoryName} &middot; Ordered {item.orderCount}x
                    </div>
                  </div>
                  <StatusBadge status={item.availableNow ? (item.product?.stockStatus || 'IN_STOCK') : 'OUT_OF_STOCK'} />
                </div>
                <div style={{ fontSize: '0.86rem', color: 'var(--color-text-muted)' }}>
                  {item.product ? (
                    <>
                      Current price: <strong>{formatCurrency(item.product.price)}</strong> / {item.unit}
                    </>
                  ) : (
                    <>Currently unavailable from farm</>
                  )}
                </div>
                <div style={{ display: 'flex', gap: '0.45rem', flexWrap: 'wrap', marginTop: 'auto' }}>
                  <Link to={`/products/${item.productId}`} className="btn btn-outline btn-sm" style={{ flex: 1 }}>
                    {item.availableNow ? 'View' : 'Find Alternatives'}
                  </Link>
                  {item.availableNow && onAddToCart && (
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      onClick={() => onAddToCart(item.productId)}
                    >
                      Reorder +1
                    </button>
                  )}
                </div>
              </article>
            ))}
          </div>
        </div>
      )}

      {recentProducts.length > 0 && (
        <div>
          <h3 style={{ margin: '0 0 0.55rem', fontSize: '1rem' }}>Recently Viewed</h3>
          <div className="grid-3">
            {recentProducts.map((item) => {
              const thumb = resolveImageUrl(item.primaryImageUrl);
              return (
                <Link
                  key={item.id}
                  to={`/products/${item.id}`}
                  className="card"
                  style={{
                    textDecoration: 'none',
                    color: 'inherit',
                    padding: '0.75rem',
                    display: 'flex',
                    alignItems: 'center',
                    gap: '0.75rem',
                  }}
                >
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
                      {item.categoryName || 'Item'}
                    </div>
                  )}
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontWeight: 700, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                      {item.name}
                    </div>
                    <div style={{ fontSize: '0.82rem', color: 'var(--color-text-muted)' }}>
                      {item.categoryName}
                      {item.price !== null ? ` · ${formatCurrency(item.price)}` : ''}
                    </div>
                  </div>
                </Link>
              );
            })}
          </div>
        </div>
      )}
    </section>
  );
}
