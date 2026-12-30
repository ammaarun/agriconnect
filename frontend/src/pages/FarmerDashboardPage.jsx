import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient, { extractApiError, formatCurrency, formatDateTime } from '../api/client';
import { getFarmerIntelligenceOverview } from '../api/farmerIntelligence';
import FarmerAssistantPanel from '../components/FarmerAssistantPanel';
import FarmerIntelligenceSection from '../components/FarmerIntelligenceSection';
import StatusBadge from '../components/StatusBadge';

export default function FarmerDashboardPage() {
  const [dashboard, setDashboard] = useState(null);
  const [intelligence, setIntelligence] = useState(null);
  const [intelligenceError, setIntelligenceError] = useState('');
  const [intelligenceLoading, setIntelligenceLoading] = useState(true);
  const [loading, setLoading] = useState(true);
  const [errorMsg, setErrorMsg] = useState('');

  useEffect(() => {
    let cancelled = false;
    Promise.allSettled([apiClient.get('/farmer/dashboard'), getFarmerIntelligenceOverview()])
      .then(([dashResult, intelResult]) => {
        if (cancelled) return;
        if (dashResult.status === 'fulfilled') {
          setDashboard(dashResult.value.data);
        } else {
          setErrorMsg(extractApiError(dashResult.reason, 'Could not load farmer dashboard.').message);
        }
        if (intelResult.status === 'fulfilled') {
          setIntelligence(intelResult.value);
        } else {
          setIntelligenceError(
            extractApiError(intelResult.reason, 'Could not load Farmer Intelligence metrics.').message
          );
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
          setIntelligenceLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  if (loading) return <p role="status">Loading farm dashboard...</p>;
  if (errorMsg) return <div className="alert alert-error">{errorMsg}</div>;

  return (
    <div className="form-stack" style={{ gap: '1.5rem' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '1rem' }}>
        <div>
          <h1 style={{ marginBottom: '0.2rem' }}>Farmer Dashboard</h1>
          <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
            <span>Account Status:</span>
            <StatusBadge status={dashboard.approvalStatus} />
          </div>
        </div>
        <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
          <Link to="/farmer/intelligence" className="btn btn-primary">Intelligence Hub</Link>
          <Link to="/farmer/products" className="btn btn-outline">Manage Products</Link>
          <Link to="/farmer/orders" className="btn btn-accent">Manage Orders</Link>
        </div>
      </div>

      {dashboard.approvalStatus !== 'APPROVED' && (
        <div className="alert alert-info">
          Only APPROVED farmers can create or sell products. Please keep your farm profile complete while awaiting admin review.
        </div>
      )}

      <div className="grid-4">
        <div className="stat-card">
          <div className="stat-label">Active Products</div>
          <div className="stat-value">{dashboard.totalActiveProducts}</div>
          <small style={{ color: 'var(--color-text-muted)' }}>
            {dashboard.approvedProducts} approved &middot; {dashboard.pendingProducts} pending
          </small>
        </div>
        <div className="stat-card accent">
          <div className="stat-label">Pending Orders</div>
          <div className="stat-value">{dashboard.pendingOrders}</div>
          <small style={{ color: 'var(--color-text-muted)' }}>
            {dashboard.shippedOrders} shipped &middot; {dashboard.deliveredOrders} delivered
          </small>
        </div>
        <div className="stat-card">
          <div className="stat-label">Earned Revenue</div>
          <div className="stat-value">{formatCurrency(dashboard.totalEarnings)}</div>
        </div>
        <div className="stat-card accent">
          <div className="stat-label">Pending Earnings</div>
          <div className="stat-value">{formatCurrency(dashboard.pendingEarnings)}</div>
        </div>
      </div>

      <FarmerIntelligenceSection
        overview={intelligence}
        loading={intelligenceLoading}
        error={intelligenceError}
      />

      <FarmerAssistantPanel />

      <section className="card">
        <div className="card-header">
          <h2 style={{ margin: 0 }}>Low-Stock Alerts</h2>
          <Link to="/farmer/products" className="btn btn-outline btn-sm">Restock</Link>
        </div>
        {dashboard.lowStockProductList?.length === 0 ? (
          <p style={{ margin: 0 }}>All active products have healthy stock levels.</p>
        ) : (
          <ul style={{ margin: 0, paddingLeft: '1.1rem' }}>
            {dashboard.lowStockProductList.map((p) => (
              <li key={p.id}>
                <strong>{p.name}</strong> — {p.availableQuantity} {p.unit} remaining
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="card table-container">
        <div className="card-header">
          <h2 id="farmer-recent-orders" style={{ margin: 0 }}>Recent Farm Shipments</h2>
          <Link to="/farmer/orders" className="btn btn-outline btn-sm">All Orders</Link>
        </div>
        {dashboard.recentOrders?.length === 0 ? (
          <p style={{ margin: 0 }}>No farm orders received yet.</p>
        ) : (
          <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="farmer-recent-orders">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">Order #</th>
                  <th scope="col">Customer</th>
                  <th scope="col">Date</th>
                  <th scope="col">Status</th>
                  <th scope="col">Total</th>
                </tr>
              </thead>
              <tbody>
                {dashboard.recentOrders.map((fo) => (
                  <tr key={fo.id}>
                    <th scope="row" data-label="Order #">{fo.orderNumber}</th>
                    <td data-label="Customer">{fo.customerName}</td>
                    <td data-label="Date">{formatDateTime(fo.createdAt)}</td>
                    <td data-label="Status"><StatusBadge status={fo.status} /></td>
                    <td data-label="Total">{formatCurrency(fo.totalAmount)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
