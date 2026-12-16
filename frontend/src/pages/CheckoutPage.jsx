import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import apiClient, { extractApiError, formatCurrency } from '../api/client';
import { useCart } from '../context/CartContext';
import FormField from '../components/FormField';

const EMPTY_ADDRESS = {
  label: 'Home',
  recipientName: '',
  phone: '',
  addressLine1: '',
  addressLine2: '',
  city: '',
  district: '',
  state: '',
  pincode: '',
  defaultAddress: true,
};

export default function CheckoutPage() {
  const { cart, refreshCounts } = useCart();
  const navigate = useNavigate();

  const [addresses, setAddresses] = useState([]);
  const [selectedAddressId, setSelectedAddressId] = useState('');
  const [paymentMethod, setPaymentMethod] = useState('COD');
  const [preview, setPreview] = useState(null);
  const [showNewAddressForm, setShowNewAddressForm] = useState(false);
  const [addressForm, setAddressForm] = useState(EMPTY_ADDRESS);
  const [fieldErrors, setFieldErrors] = useState({});
  const [errorMsg, setErrorMsg] = useState('');
  const [statusMsg, setStatusMsg] = useState('');
  const [placingOrder, setPlacingOrder] = useState(false);
  const [createdOrder, setCreatedOrder] = useState(null);
  const [razorpayOrder, setRazorpayOrder] = useState(null);
  const [verifyForm, setVerifyForm] = useState({ razorpayPaymentId: '', razorpaySignature: '' });

  const loadAddresses = useCallback(async () => {
    try {
      const { data } = await apiClient.get('/consumer/addresses');
      setAddresses(data || []);
      const defaultAddr = data?.find((a) => a.defaultAddress) || data?.[0];
      if (defaultAddr) setSelectedAddressId(defaultAddr.id);
      else setShowNewAddressForm(true);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not load addresses.').message);
    }
  }, []);

  useEffect(() => {
    loadAddresses();
  }, [loadAddresses]);

  useEffect(() => {
    if (!selectedAddressId || cart.items.length === 0) {
      setPreview(null);
      return;
    }
    setErrorMsg('');
    apiClient
      .post('/consumer/checkout/preview', { addressId: selectedAddressId, paymentMethod })
      .then((res) => setPreview(res.data))
      .catch((err) => {
        setPreview(null);
        setErrorMsg(extractApiError(err, 'Could not calculate checkout preview.').message);
      });
  }, [selectedAddressId, paymentMethod, cart.items.length]);

  const handleSaveAddress = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    setFieldErrors({});
    try {
      const { data } = await apiClient.post('/consumer/addresses', addressForm);
      setAddresses((prev) => [data, ...prev]);
      setSelectedAddressId(data.id);
      setShowNewAddressForm(false);
      setAddressForm(EMPTY_ADDRESS);
      setStatusMsg('Delivery address saved.');
    } catch (err) {
      const parsed = extractApiError(err, 'Could not save address.');
      setErrorMsg(parsed.message);
      setFieldErrors(parsed.fieldErrors);
    }
  };

  const handlePlaceOrder = async () => {
    if (!selectedAddressId) return;
    setErrorMsg('');
    setPlacingOrder(true);
    try {
      const key = preview?.suggestedIdempotencyKey || crypto.randomUUID();
      const { data: order } = await apiClient.post(
        '/consumer/orders',
        { addressId: selectedAddressId, paymentMethod },
        { headers: { 'Idempotency-Key': key } }
      );
      await refreshCounts();

      if (paymentMethod === 'COD') {
        await apiClient.post('/consumer/payments/cod', { orderId: order.id });
        navigate(`/consumer/orders/${order.id}`, { replace: true });
        return;
      }

      const { data: rpOrder } = await apiClient.post('/consumer/payments/razorpay/order', { orderId: order.id });
      setCreatedOrder(order);
      setRazorpayOrder(rpOrder);
      setStatusMsg('Order created! Complete online payment verification below.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Order placement failed.').message);
    } finally {
      setPlacingOrder(false);
    }
  };

  const handleVerifyOnlinePayment = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    try {
      await apiClient.post('/consumer/payments/razorpay/verify', {
        orderId: createdOrder.id,
        razorpayOrderId: razorpayOrder.razorpayOrderId,
        razorpayPaymentId: verifyForm.razorpayPaymentId.trim(),
        razorpaySignature: verifyForm.razorpaySignature.trim(),
      });
      navigate(`/consumer/orders/${createdOrder.id}`, { replace: true });
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Payment signature verification failed.').message);
    }
  };

  if (createdOrder && razorpayOrder) {
    return (
      <div className="card" style={{ maxWidth: '640px', marginInline: 'auto' }}>
        <h1>Complete Online Payment</h1>
        <p>
          Order <strong>{createdOrder.orderNumber}</strong> &middot; Amount:{' '}
          <strong>{formatCurrency(razorpayOrder.amount)}</strong>
        </p>
        <p style={{ fontSize: '0.9rem', color: 'var(--color-text-muted)' }}>
          Razorpay Order ID: <code>{razorpayOrder.razorpayOrderId}</code>
        </p>
        {statusMsg && <div className="alert alert-success">{statusMsg}</div>}
        {errorMsg && <div className="alert alert-error">{errorMsg}</div>}
        <form onSubmit={handleVerifyOnlinePayment} className="form-stack">
          <FormField
            label="Razorpay Payment ID"
            name="razorpayPaymentId"
            value={verifyForm.razorpayPaymentId}
            onChange={(e) => setVerifyForm((prev) => ({ ...prev, razorpayPaymentId: e.target.value }))}
            placeholder="pay_..."
            required
          />
          <FormField
            label="Razorpay Signature"
            name="razorpaySignature"
            value={verifyForm.razorpaySignature}
            onChange={(e) => setVerifyForm((prev) => ({ ...prev, razorpaySignature: e.target.value }))}
            required
          />
          <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap' }}>
            <button type="submit" className="btn btn-primary">
              Verify &amp; Confirm Payment
            </button>
            <Link to={`/consumer/orders/${createdOrder.id}`} className="btn btn-outline">
              View Order Status
            </Link>
          </div>
        </form>
      </div>
    );
  }

  return (
    <div className="form-stack" style={{ gap: '1.5rem' }}>
      <h1>Checkout</h1>

      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      {cart.items.length === 0 ? (
        <div className="card">
          <p>Your cart is empty. Add products before checking out.</p>
          <Link to="/" className="btn btn-primary">Browse Marketplace</Link>
        </div>
      ) : (
        <div className="grid-2" style={{ gridTemplateColumns: 'minmax(0, 1.4fr) minmax(280px, 1fr)' }}>
          <div className="form-stack">
            <section className="card">
              <div className="card-header">
                <h2 style={{ margin: 0 }}>1. Delivery Address</h2>
                <button
                  type="button"
                  className="btn btn-outline btn-sm"
                  onClick={() => setShowNewAddressForm((prev) => !prev)}
                >
                  {showNewAddressForm ? 'Cancel New Address' : '+ Add Address'}
                </button>
              </div>

              {addresses.length > 0 && (
                <div className="form-stack" style={{ gap: '0.6rem' }}>
                  {addresses.map((addr) => (
                    <label
                      key={addr.id}
                      style={{
                        display: 'flex',
                        gap: '0.75rem',
                        padding: '0.75rem',
                        borderRadius: 'var(--radius-sm)',
                        border:
                          selectedAddressId === addr.id
                            ? '2px solid var(--color-green-700)'
                            : '1px solid var(--color-border)',
                        cursor: 'pointer',
                      }}
                    >
                      <input
                        type="radio"
                        name="selectedAddress"
                        checked={selectedAddressId === addr.id}
                        onChange={() => setSelectedAddressId(addr.id)}
                      />
                      <div>
                        <strong>{addr.label || 'Address'} — {addr.recipientName}</strong> ({addr.phone})
                        <div style={{ fontSize: '0.88rem', color: 'var(--color-text-muted)' }}>
                          {addr.addressLine1}
                          {addr.addressLine2 ? `, ${addr.addressLine2}` : ''}, {addr.city}, {addr.state} - {addr.pincode}
                        </div>
                        {!addr.serviceable && (
                          <span className="badge badge-red">Currently not serviceable</span>
                        )}
                      </div>
                    </label>
                  ))}
                </div>
              )}

              {showNewAddressForm && (
                <form onSubmit={handleSaveAddress} className="form-stack" style={{ marginTop: '1rem' }} noValidate>
                  <div className="grid-2">
                    <FormField
                      label="Address Label"
                      name="label"
                      value={addressForm.label}
                      onChange={(e) => setAddressForm((prev) => ({ ...prev, label: e.target.value }))}
                      placeholder="Home / Office"
                      error={fieldErrors.label}
                    />
                    <FormField
                      label="Recipient Name"
                      name="recipientName"
                      value={addressForm.recipientName}
                      onChange={(e) => setAddressForm((prev) => ({ ...prev, recipientName: e.target.value }))}
                      autoComplete="name"
                      error={fieldErrors.recipientName}
                      required
                    />
                  </div>

                  <div className="grid-2">
                    <FormField
                      label="Mobile Number"
                      name="phone"
                      type="tel"
                      value={addressForm.phone}
                      onChange={(e) => setAddressForm((prev) => ({ ...prev, phone: e.target.value }))}
                      autoComplete="tel"
                      hint="10-digit mobile number"
                      error={fieldErrors.phone}
                      required
                    />
                    <FormField
                      label="Pincode"
                      name="pincode"
                      value={addressForm.pincode}
                      onChange={(e) => setAddressForm((prev) => ({ ...prev, pincode: e.target.value }))}
                      autoComplete="postal-code"
                      hint="6-digit Indian pincode"
                      error={fieldErrors.pincode}
                      required
                    />
                  </div>

                  <FormField
                    label="Address Line 1"
                    name="addressLine1"
                    value={addressForm.addressLine1}
                    onChange={(e) => setAddressForm((prev) => ({ ...prev, addressLine1: e.target.value }))}
                    autoComplete="address-line1"
                    error={fieldErrors.addressLine1}
                    required
                  />

                  <FormField
                    label="Address Line 2 (Optional)"
                    name="addressLine2"
                    value={addressForm.addressLine2}
                    onChange={(e) => setAddressForm((prev) => ({ ...prev, addressLine2: e.target.value }))}
                    autoComplete="address-line2"
                    error={fieldErrors.addressLine2}
                  />

                  <div className="grid-3">
                    <FormField
                      label="City"
                      name="city"
                      value={addressForm.city}
                      onChange={(e) => setAddressForm((prev) => ({ ...prev, city: e.target.value }))}
                      autoComplete="address-level2"
                      error={fieldErrors.city}
                      required
                    />
                    <FormField
                      label="District"
                      name="district"
                      value={addressForm.district}
                      onChange={(e) => setAddressForm((prev) => ({ ...prev, district: e.target.value }))}
                      error={fieldErrors.district}
                    />
                    <FormField
                      label="State"
                      name="state"
                      value={addressForm.state}
                      onChange={(e) => setAddressForm((prev) => ({ ...prev, state: e.target.value }))}
                      autoComplete="address-level1"
                      error={fieldErrors.state}
                      required
                    />
                  </div>

                  <button type="submit" className="btn btn-primary" style={{ alignSelf: 'flex-start' }}>
                    Save Delivery Address
                  </button>
                </form>
              )}
            </section>

            <section className="card">
              <h2>2. Payment Method</h2>
              <div style={{ display: 'flex', gap: '1rem', flexWrap: 'wrap' }}>
                <label style={{ display: 'flex', alignItems: 'center', gap: '0.4rem', fontWeight: 600 }}>
                  <input
                    type="radio"
                    name="paymentMethod"
                    value="COD"
                    checked={paymentMethod === 'COD'}
                    onChange={() => setPaymentMethod('COD')}
                  />
                  Cash on Delivery (COD)
                </label>
                <label style={{ display: 'flex', alignItems: 'center', gap: '0.4rem', fontWeight: 600 }}>
                  <input
                    type="radio"
                    name="paymentMethod"
                    value="ONLINE"
                    checked={paymentMethod === 'ONLINE'}
                    onChange={() => setPaymentMethod('ONLINE')}
                  />
                  Online Payment (Razorpay)
                </label>
              </div>
            </section>
          </div>

          <aside className="card" style={{ alignSelf: 'start' }}>
            <h2>Order Summary</h2>
            {!preview ? (
              <p style={{ color: 'var(--color-text-muted)' }}>
                Select a serviceable delivery address to view per-farm shipments and delivery fees.
              </p>
            ) : (
              <div className="form-stack">
                {preview.farmerShipments?.map((group) => (
                  <div
                    key={group.farmerId}
                    style={{ paddingBottom: '0.75rem', borderBottom: '1px solid var(--color-border)' }}
                  >
                    <strong>Shipment: {group.farmName}</strong>
                    <ul style={{ margin: '0.35rem 0', paddingLeft: '1.1rem', fontSize: '0.88rem' }}>
                      {group.items.map((item) => (
                        <li key={item.productId}>
                          {item.productName} &times; {item.quantity} {item.unit} — {formatCurrency(item.lineTotal)}
                        </li>
                      ))}
                    </ul>
                    <div style={{ fontSize: '0.84rem', color: 'var(--color-text-muted)' }}>
                      Delivery charge: {formatCurrency(group.deliveryCharge)}
                    </div>
                  </div>
                ))}

                <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                  <span>Items Subtotal</span>
                  <span>{formatCurrency(preview.subtotal)}</span>
                </div>
                <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                  <span>Total Delivery</span>
                  <span>{formatCurrency(preview.deliveryCharge)}</span>
                </div>
                <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '1.15rem', fontWeight: 800 }}>
                  <span>Payable Total</span>
                  <span>{formatCurrency(preview.totalAmount)}</span>
                </div>

                <button
                  type="button"
                  className="btn btn-accent"
                  disabled={placingOrder}
                  onClick={handlePlaceOrder}
                >
                  {placingOrder ? 'Placing Order...' : `Place Order (${paymentMethod})`}
                </button>
              </div>
            )}
          </aside>
        </div>
      )}
    </div>
  );
}
