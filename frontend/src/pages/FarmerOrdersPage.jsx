import { useCallback, useEffect, useState } from 'react';
import apiClient, { extractApiError, formatCurrency, formatDateTime } from '../api/client';
import { getFarmerSalesAnalytics } from '../api/farmerIntelligence';
import FarmerSalesInsightsSection from '../components/FarmerSalesInsightsSection';
import StatusBadge from '../components/StatusBadge';

const NEXT_STATUS_OPTIONS = {
  PLACED: ['CONFIRMED', 'REJECTED'],
  CONFIRMED: ['PROCESSING', 'PACKED'],
  PROCESSING: ['PACKED'],
  PACKED: ['SHIPPED'],
  SHIPPED: ['OUT_FOR_DELIVERY', 'DELIVERED'],
  OUT_FOR_DELIVERY: ['DELIVERED'],
};

export default function FarmerOrdersPage() {
  const [orders, setOrders] = useState([]);
  const [statusFilter, setStatusFilter] = useState('');
  const [notesByOrder, setNotesByOrder] = useState({});
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [loading, setLoading] = useState(true);
  const [salesWindowDays, setSalesWindowDays] = useState(30);
  const [salesAnalytics, setSalesAnalytics] = useState(null);
  const [salesLoading, setSalesLoading] = useState(true);
  const [salesError, setSalesError] = useState('');

  const loadSalesAnalytics = useCallback(async (days) => {
    setSalesLoading(true);
    setSalesError('');
    try {
      const data = await getFarmerSalesAnalytics(days);
      setSalesAnalytics(data);
    } catch (err) {
      setSalesError(extractApiError(err, 'Could not load sales & business insights.').message);
    } finally {
      setSalesLoading(false);
    }
  }, []);

  const loadOrders = useCallback(async () => {
    setLoading(true);
    try {
      const { data } = await apiClient.get('/farmer/orders', {
        params: { status: statusFilter || undefined, page: 0, size: 30 },
      });
      setOrders(data?.content || []);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not load farm orders.').message);
    } finally {
      setLoading(false);
    }
  }, [statusFilter]);

  useEffect(() => {
    loadOrders();
  }, [loadOrders]);

  useEffect(() => {
    loadSalesAnalytics(salesWindowDays);
  }, [loadSalesAnalytics, salesWindowDays]);

  const handleStatusChange = async (farmerOrderId, targetStatus) => {
    setErrorMsg('');
    setStatusMsg('');
    try {
      await apiClient.patch(`/farmer/orders/${farmerOrderId}/status`, {
        status: targetStatus,
        note: (notesByOrder[farmerOrderId] || '').trim() || undefined,
      });
      setStatusMsg(`Updated order status to ${targetStatus}.`);
      loadOrders();
      loadSalesAnalytics(salesWindowDays);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not update order status.').message);
    }
  };

  return (
    <div className="form-stack">
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem' }}>
        <h1 style={{ margin: 0 }}>Farm Orders</h1>
        <select
          aria-label="Filter farm orders by status"
          className="form-select"
          style={{ width: 'auto' }}
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
        >
          <option value="">All Statuses</option>
          <option value="PLACED">PLACED</option>
          <option value="CONFIRMED">CONFIRMED</option>
          <option value="PROCESSING">PROCESSING</option>
          <option value="PACKED">PACKED</option>
          <option value="SHIPPED">SHIPPED</option>
          <option value="OUT_FOR_DELIVERY">OUT_FOR_DELIVERY</option>
          <option value="DELIVERED">DELIVERED</option>
          <option value="REJECTED">REJECTED</option>
          <option value="CANCELLED">CANCELLED</option>
        </select>
      </div>

      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      <FarmerSalesInsightsSection
        analytics={salesAnalytics}
        windowDays={salesWindowDays}
        onWindowChange={setSalesWindowDays}
        loading={salesLoading}
        error={salesError}
      />

      {loading ? (
        <p role="status">Loading farm orders...</p>
      ) : orders.length === 0 ? (
        <div className="card">
          <p style={{ margin: 0 }}>No farm orders match this filter.</p>
        </div>
      ) : (
        <div className="form-stack">
          {orders.map((fo) => {
            const nextOptions = NEXT_STATUS_OPTIONS[fo.status] || [];
            return (
              <article key={fo.id} className="card">
                <div className="card-header">
                  <div>
                    <h2 style={{ marginBottom: '0.2rem', fontSize: '1.15rem' }}>
                      Order {fo.orderNumber} &middot; {fo.customerName}
                    </h2>
                    <small style={{ color: 'var(--color-text-muted)' }}>{formatDateTime(fo.createdAt)}</small>
                  </div>
                  <div style={{ textAlign: 'right' }}>
                    <StatusBadge status={fo.status} />
                    <div style={{ fontWeight: 800, marginTop: '0.25rem' }}>{formatCurrency(fo.totalAmount)}</div>
                  </div>
                </div>

                <ul style={{ paddingLeft: '1.1rem', marginBlock: '0.5rem' }}>
                  {fo.items?.map((item) => (
                    <li key={item.id}>
                      {item.productName} &times; {item.quantity} {item.unit} ({formatCurrency(item.lineTotal)})
                    </li>
                  ))}
                </ul>

                {fo.shippingAddress && (
                  <p style={{ fontSize: '0.86rem', color: 'var(--color-text-muted)' }}>
                    <strong>Deliver to:</strong> {fo.shippingAddress.name}, {fo.shippingAddress.addressLine1},{' '}
                    {fo.shippingAddress.city}, {fo.shippingAddress.state} - {fo.shippingAddress.pincode}
                  </p>
                )}

                {nextOptions.length > 0 && (
                  <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap', alignItems: 'center', marginTop: '0.75rem' }}>
                    <input
                      type="text"
                      className="form-input"
                      style={{ flex: '1 1 220px' }}
                      placeholder="Optional status note (required when rejecting)"
                      value={notesByOrder[fo.id] || ''}
                      onChange={(e) => setNotesByOrder((prev) => ({ ...prev, [fo.id]: e.target.value }))}
                    />
                    {nextOptions.map((target) => (
                      <button
                        key={target}
                        type="button"
                        className={`btn btn-sm ${target === 'REJECTED' ? 'btn-danger' : 'btn-primary'}`}
                        onClick={() => handleStatusChange(fo.id, target)}
                      >
                        Mark {target.replaceAll('_', ' ')}
                      </button>
                    ))}
                  </div>
                )}
              </article>
            );
          })}
        </div>
      )}
    </div>
  );
}
