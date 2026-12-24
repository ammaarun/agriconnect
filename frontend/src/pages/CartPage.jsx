import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { extractApiError, formatCurrency, resolveImageUrl } from '../api/client';
import { useCart } from '../context/CartContext';
import StatusBadge from '../components/StatusBadge';

function CartItemCard({ item, busy, onUpdateQty, onRemove }) {
  const [qtyDraft, setQtyDraft] = useState(String(item.quantity));
  const [imgFailed, setImgFailed] = useState(false);
  const img = resolveImageUrl(item.primaryImageUrl);
  const numericQty = Number(item.quantity) || 1;

  useEffect(() => {
    setQtyDraft(String(item.quantity));
  }, [item.quantity]);

  useEffect(() => {
    setImgFailed(false);
  }, [item.primaryImageUrl]);

  const commitDraft = () => {
    const parsed = Number(qtyDraft);
    if (Number.isNaN(parsed) || parsed <= 0) {
      setQtyDraft(String(item.quantity));
      return;
    }
    if (parsed !== Number(item.quantity)) {
      onUpdateQty(item.productId, parsed);
    }
  };

  const handleStep = (delta) => {
    const nextQty = Number(Math.max(1, numericQty + delta).toFixed(2));
    if (nextQty === Number(item.quantity)) return;
    setQtyDraft(String(nextQty));
    onUpdateQty(item.productId, nextQty);
  };

  return (
    <article className="card cart-item-card">
      <div className="cart-item-main">
        <Link to={`/products/${item.productId}`} className="cart-item-media-link" tabIndex={-1} aria-hidden="true">
          {img && !imgFailed ? (
            <img src={img} alt="" className="cart-item-thumb" onError={() => setImgFailed(true)} />
          ) : (
            <div className="cart-item-placeholder">Produce</div>
          )}
        </Link>

        <div className="cart-item-info">
          <div className="cart-item-header">
            <Link to={`/products/${item.productId}`} className="cart-item-title">
              {item.productName}
            </Link>
            <StatusBadge status={item.stockStatus} />
          </div>
          <p className="cart-item-meta">Farm: {item.farmName}</p>
          <p className="cart-item-unit-price">
            {formatCurrency(item.unitPrice)} <span className="cart-unit-suffix">/ {item.unit}</span>
          </p>
        </div>
      </div>

      <div className="cart-item-controls">
        <div className="cart-qty-group">
          <span className="cart-qty-label">Qty</span>
          <div className="cart-qty-stepper">
            <button
              type="button"
              className="btn btn-ghost btn-sm cart-qty-btn"
              aria-label={`Decrease quantity of ${item.productName}`}
              disabled={busy || numericQty <= 1}
              onClick={() => handleStep(-1)}
            >
              &minus;
            </button>
            <input
              type="number"
              min="0.01"
              step="0.01"
              aria-label={`Quantity for ${item.productName}`}
              className="form-input cart-qty-input"
              value={qtyDraft}
              disabled={busy}
              onChange={(e) => setQtyDraft(e.target.value)}
              onBlur={commitDraft}
              onKeyDown={(e) => {
                if (e.key === 'Enter') {
                  e.preventDefault();
                  commitDraft();
                }
              }}
            />
            <button
              type="button"
              className="btn btn-ghost btn-sm cart-qty-btn"
              aria-label={`Increase quantity of ${item.productName}`}
              disabled={busy}
              onClick={() => handleStep(1)}
            >
              +
            </button>
          </div>
        </div>

        <div className="cart-item-actions">
          <div className="cart-line-total">
            <span className="cart-line-total-label">Line Total</span>
            <strong className="cart-line-total-value">{formatCurrency(item.lineTotal)}</strong>
          </div>
          <button
            type="button"
            className="btn btn-ghost btn-sm cart-remove-btn"
            disabled={busy}
            onClick={() => onRemove(item.productId)}
          >
            Remove
          </button>
        </div>
      </div>
    </article>
  );
}

export default function CartPage() {
  const { cart, updateCartItem, removeCartItem, clearCart } = useCart();
  const [errorMsg, setErrorMsg] = useState('');
  const [statusMsg, setStatusMsg] = useState('');
  const [busyId, setBusyId] = useState(null);

  const handleQtyChange = async (productId, newQty) => {
    setErrorMsg('');
    setStatusMsg('');
    const qty = Number(newQty);
    if (Number.isNaN(qty) || qty <= 0) return;
    setBusyId(productId);
    try {
      await updateCartItem(productId, qty);
      setStatusMsg('Cart updated.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not update cart item.').message);
    } finally {
      setBusyId(null);
    }
  };

  const handleRemove = async (productId) => {
    setErrorMsg('');
    setStatusMsg('');
    setBusyId(productId);
    try {
      await removeCartItem(productId);
      setStatusMsg('Removed item from cart.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not remove item.').message);
    } finally {
      setBusyId(null);
    }
  };

  const handleClearCart = async () => {
    setErrorMsg('');
    setStatusMsg('');
    setBusyId('clear');
    try {
      await clearCart();
      setStatusMsg('Cart cleared.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not clear cart.').message);
    } finally {
      setBusyId(null);
    }
  };

  return (
    <div className="form-stack cart-page">
      <div className="page-header-row">
        <h1 className="page-title">Shopping Cart ({cart.itemCount})</h1>
        {cart.items?.length > 0 && (
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            disabled={busyId === 'clear'}
            onClick={handleClearCart}
          >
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
        <div className="cart-layout">
          <div className="form-stack cart-items-list">
            {cart.items.map((item) => (
              <CartItemCard
                key={item.id}
                item={item}
                busy={busyId === item.productId || busyId === 'clear'}
                onUpdateQty={handleQtyChange}
                onRemove={handleRemove}
              />
            ))}
          </div>

          <aside className="card cart-summary-card" aria-label="Cart Summary">
            <h2>Cart Summary</h2>
            <div className="cart-summary-row">
              <span>Subtotal ({cart.itemCount} item{cart.itemCount === 1 ? '' : 's'})</span>
              <strong>{formatCurrency(cart.subtotal)}</strong>
            </div>
            <p className="cart-summary-note">
              Delivery charges per farm shipment are calculated at checkout based on your delivery address.
            </p>
            <Link to="/consumer/checkout" className="btn btn-accent cart-checkout-btn">
              Proceed to Checkout
            </Link>
          </aside>
        </div>
      )}
    </div>
  );
}
