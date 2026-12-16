import { useState } from 'react';
import { Link } from 'react-router-dom';
import { extractApiError, formatCurrency, resolveImageUrl } from '../api/client';
import { useCart } from '../context/CartContext';
import StatusBadge from '../components/StatusBadge';

export default function CartPage() {
  const { cart, updateCartItem, removeCartItem, clearCart } = useCart();
  const [errorMsg, setErrorMsg] = useState('');
  const [statusMsg, setStatusMsg] = useState('');

  const handleQtyChange = async (productId, newQty) => {
    setErrorMsg('');
    setStatusMsg('');
    const qty = Number(newQty);
    if (Number.isNaN(qty) || qty <= 0) return;
    try {
      await updateCartItem(productId, qty);
      setStatusMsg('Cart updated.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not update cart item.').message);
    }
  };

  const handleRemove = async (productId) => {
    setErrorMsg('');
    try {
      await removeCartItem(productId);
      setStatusMsg('Removed item from cart.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not remove item.').message);
    }
  };

  return (
    <div className="form-stack" style={{ gap: '1.25rem' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '1rem' }}>
        <h1 style={{ margin: 0 }}>Shopping Cart ({cart.itemCount})</h1>
        {cart.items?.length > 0 && (
          <button type="button" className="btn btn-ghost btn-sm" onClick={() => clearCart()}>
            Clear Cart
          </button>
        )}
      </div>

      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      {cart.items?.length === 0 ? (
        <div className="card">
          <p>Your cart is empty.</p>
          <Link to="/" className="btn btn-primary">
            Explore Fresh Produce
          </Link>
        </div>
      ) : (
        <div className="grid-2" style={{ gridTemplateColumns: 'minmax(0, 2fr) minmax(260px, 1fr)' }}>
          <div className="form-stack">
            {cart.items.map((item) => {
              const img = resolveImageUrl(item.primaryImageUrl);
              return (
                <article key={item.id} className="card" style={{ display: 'flex', gap: '1rem', flexWrap: 'wrap' }}>
                  {img ? (
                    <img
                      src={img}
                      alt={item.productName}
                      style={{ width: '104px', height: '84px', objectFit: 'cover', borderRadius: 'var(--radius-sm)' }}
                    />
                  ) : (
                    <div
                      className="product-placeholder"
                      style={{ width: '104px', height: '84px', borderRadius: 'var(--radius-sm)' }}
                    >
                      Produce
                    </div>
                  )}
                  <div style={{ flex: 1, minWidth: '200px' }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem', flexWrap: 'wrap' }}>
                      <Link to={`/products/${item.productId}`} style={{ fontWeight: 700, textDecoration: 'none' }}>
                        {item.productName}
                      </Link>
                      <StatusBadge status={item.stockStatus} />
                    </div>
                    <p style={{ marginBlock: '0.2rem', fontSize: '0.86rem', color: 'var(--color-text-muted)' }}>
                      Farm: {item.farmName} &middot; {formatCurrency(item.unitPrice)} / {item.unit}
                    </p>
                    <div style={{ display: 'flex', gap: '0.6rem', alignItems: 'center', marginTop: '0.5rem', flexWrap: 'wrap' }}>
                      <label style={{ fontSize: '0.85rem', fontWeight: 600 }}>
                        Qty:{' '}
                        <input
                          type="number"
                          min="0.01"
                          step="0.01"
                          className="form-input"
                          style={{ width: '92px', display: 'inline-block' }}
                          defaultValue={item.quantity}
                          onBlur={(e) => {
                            if (Number(e.target.value) !== Number(item.quantity)) {
                              handleQtyChange(item.productId, e.target.value);
                            }
                          }}
                        />
                      </label>
                      <strong>Line Total: {formatCurrency(item.lineTotal)}</strong>
                      <button type="button" className="btn btn-ghost btn-sm" onClick={() => handleRemove(item.productId)}>
                        Remove
                      </button>
                    </div>
                  </div>
                </article>
              );
            })}
          </div>

          <aside className="card" style={{ alignSelf: 'start' }}>
            <h2>Cart Summary</h2>
            <p style={{ display: 'flex', justifyContent: 'space-between' }}>
              <span>Subtotal</span>
              <strong>{formatCurrency(cart.subtotal)}</strong>
            </p>
            <p style={{ fontSize: '0.85rem', color: 'var(--color-text-muted)' }}>
              Delivery charges per farm shipment are calculated at checkout based on your delivery address.
            </p>
            <Link to="/consumer/checkout" className="btn btn-accent" style={{ width: '100%' }}>
              Proceed to Checkout
            </Link>
          </aside>
        </div>
      )}
    </div>
  );
}
