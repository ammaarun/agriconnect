import ProductCard from './ProductCard';

export default function ProductDiscoveryShelf({
  headingId,
  title,
  subtitle = '',
  headerAction = null,
  items = [],
  loading = false,
  loadingText = 'Loading fresh picks...',
  errorMsg = '',
  emptyText = '',
  hideWhenEmpty = false,
  hideOnError = false,
  isConsumer = false,
  onAddToCart,
  onAddToWishlist,
  className = 'discovery-shelf',
}) {
  if (!loading && errorMsg && hideOnError) {
    return null;
  }
  if (!loading && !errorMsg && items.length === 0 && hideWhenEmpty) {
    return null;
  }

  return (
    <section className={className} aria-labelledby={headingId}>
      <div className="discovery-shelf-header">
        <div>
          <h2 id={headingId} className="discovery-shelf-title">
            {title}
          </h2>
          {subtitle && <p className="discovery-shelf-subtitle">{subtitle}</p>}
        </div>
        {headerAction}
      </div>

      {loading ? (
        <p role="status" className="discovery-shelf-status">
          {loadingText}
        </p>
      ) : errorMsg ? (
        <div className="alert alert-error" role="alert">
          {errorMsg}
        </div>
      ) : items.length === 0 ? (
        emptyText ? (
          <div className="card">
            <p style={{ margin: 0, color: 'var(--color-text-muted)' }}>{emptyText}</p>
          </div>
        ) : null
      ) : (
        <div className="grid-4">
          {items.map((item) => (
            <ProductCard
              key={item.product.id}
              product={item.product}
              isConsumer={isConsumer}
              onAddToCart={onAddToCart}
              onAddToWishlist={onAddToWishlist}
              recommendationReason={item.reason}
              recommendationBadge={item.badge}
            />
          ))}
        </div>
      )}
    </section>
  );
}
