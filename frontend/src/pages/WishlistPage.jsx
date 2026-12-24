import { useState } from 'react';
import { Link } from 'react-router-dom';
import { extractApiError, formatCurrency, resolveImageUrl } from '../api/client';
import { useCart } from '../context/CartContext';
import StatusBadge from '../components/StatusBadge';

export default function WishlistPage() {
  const { wishlist, addToCart, removeFromWishlist } = useCart();
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [busyId, setBusyId] = useState(null);
  const [failedImages, setFailedImages] = useState({});

  const handleMoveToCart = async (productId) => {
    setStatusMsg('');
    setErrorMsg('');
    setBusyId(productId);
    try {
      await addToCart(productId, 1);
      await removeFromWishlist(productId);
      setStatusMsg('Moved item from wishlist to cart.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not move item to cart.').message);
    } finally {
      setBusyId(null);
    }
  };

  const handleRemove = async (productId) => {
    setStatusMsg('');
    setErrorMsg('');
    setBusyId(productId);
    try {
      await removeFromWishlist(productId);
      setStatusMsg('Removed item from wishlist.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not remove item from wishlist.').message);
    } finally {
      setBusyId(null);
    }
  };

  return (
    <div className="form-stack wishlist-page">
      <div className="page-header-row wishlist-header">
        <h1 className="page-title">My Wishlist ({wishlist.itemCount})</h1>
      </div>

      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      {wishlist.items?.length === 0 ? (
        <div className="card">
          <p>No items saved in your wishlist.</p>
          <Link to="/" className="btn btn-primary">
            Browse Products
          </Link>
        </div>
      ) : (
        <div className="grid-3 wishlist-grid">
          {wishlist.items.map((item) => {
            const img = resolveImageUrl(item.primaryImageUrl);
            const busy = busyId === item.productId;
            return (
              <article key={item.id} className="product-card wishlist-card">
                <Link to={`/products/${item.productId}`} className="wishlist-media-link">
                  {img && !failedImages[item.id] ? (
                    <img
                      className="product-thumb wishlist-thumb"
                      src={img}
                      alt={item.productName}
                      loading="lazy"
                      onError={() => setFailedImages((prev) => ({ ...prev, [item.id]: true }))}
                    />
                  ) : (
                    <div className="product-placeholder wishlist-thumb">Saved Produce</div>
                  )}
                </Link>
                <div className="product-body wishlist-body">
                  <div className="wishlist-status-row">
                    <StatusBadge status={item.stockStatus} />
                  </div>
                  <h3 className="wishlist-title">
                    <Link to={`/products/${item.productId}`} className="wishlist-title-link">
                      {item.productName}
                    </Link>
                  </h3>
                  <p className="wishlist-farm">Farm: {item.farmName}</p>
                  <div className="product-price wishlist-price">
                    {formatCurrency(item.price)} <span className="cart-unit-suffix">/ {item.unit}</span>
                  </div>
                  <div className="wishlist-actions">
                    <button
                      type="button"
                      className="btn btn-primary btn-sm wishlist-move-btn"
                      disabled={busy || !item.availableForPurchase}
                      onClick={() => handleMoveToCart(item.productId)}
                    >
                      Move to Cart
                    </button>
                    <button
                      type="button"
                      className="btn btn-ghost btn-sm wishlist-remove-btn"
                      disabled={busy}
                      onClick={() => handleRemove(item.productId)}
                    >
                      Remove
                    </button>
                  </div>
                </div>
              </article>
            );
          })}
        </div>
      )}
    </div>
  );
}
