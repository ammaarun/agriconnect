import { useState } from 'react';
import { Link } from 'react-router-dom';
import { extractApiError, formatCurrency, resolveImageUrl } from '../api/client';
import { useCart } from '../context/CartContext';
import StatusBadge from '../components/StatusBadge';

export default function WishlistPage() {
  const { wishlist, addToCart, removeFromWishlist } = useCart();
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');

  const handleMoveToCart = async (productId) => {
    setStatusMsg('');
    setErrorMsg('');
    try {
      await addToCart(productId, 1);
      await removeFromWishlist(productId);
      setStatusMsg('Moved item from wishlist to cart.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not move item to cart.').message);
    }
  };

  return (
    <div className="form-stack">
      <h1>My Wishlist ({wishlist.itemCount})</h1>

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
        <div className="grid-3">
          {wishlist.items.map((item) => {
            const img = resolveImageUrl(item.primaryImageUrl);
            return (
              <article key={item.id} className="product-card">
                {img ? (
                  <img className="product-thumb" src={img} alt={item.productName} />
                ) : (
                  <div className="product-placeholder">Saved Produce</div>
                )}
                <div className="product-body">
                  <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem' }}>
                    <StatusBadge status={item.stockStatus} />
                  </div>
                  <h3 style={{ marginBlock: '0.25rem 0' }}>
                    <Link to={`/products/${item.productId}`} style={{ textDecoration: 'none', color: 'inherit' }}>
                      {item.productName}
                    </Link>
                  </h3>
                  <p style={{ margin: 0, fontSize: '0.85rem', color: 'var(--color-text-muted)' }}>
                    Farm: {item.farmName}
                  </p>
                  <div className="product-price">
                    {formatCurrency(item.price)} / {item.unit}
                  </div>
                  <div style={{ display: 'flex', gap: '0.5rem', marginTop: 'auto' }}>
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      disabled={!item.availableForPurchase}
                      onClick={() => handleMoveToCart(item.productId)}
                    >
                      Move to Cart
                    </button>
                    <button
                      type="button"
                      className="btn btn-ghost btn-sm"
                      onClick={() => removeFromWishlist(item.productId)}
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
