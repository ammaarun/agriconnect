import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient, { extractApiError, formatCurrency } from '../api/client';

export default function AdminDashboardPage() {
  const [dashboard, setDashboard] = useState(null);
  const [loading, setLoading] = useState(true);
  const [errorMsg, setErrorMsg] = useState('');

  useEffect(() => {
    apiClient
      .get('/admin/dashboard')
      .then((res) => setDashboard(res.data))
      .catch((err) => setErrorMsg(extractApiError(err, 'Could not load admin dashboard.').message))
      .finally(() => setLoading(false));
  }, []);

  if (loading) return <p role="status">Loading admin overview...</p>;
  if (errorMsg) return <div className="alert alert-error">{errorMsg}</div>;

  return (
    <div className="form-stack" style={{ gap: '1.5rem' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '1rem' }}>
        <h1 style={{ margin: 0 }}>Admin Marketplace Overview</h1>
        <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
          <Link to="/admin/approvals" className="btn btn-primary">Review Approvals</Link>
          <Link to="/admin/categories" className="btn btn-outline">Manage Categories</Link>
          <Link to="/admin/monitoring" className="btn btn-accent">Monitoring Console</Link>
        </div>
      </div>

      <div className="grid-4">
        <div className="stat-card">
          <div className="stat-label">Total Users</div>
          <div className="stat-value">{dashboard.totalUsers}</div>
          <small style={{ color: 'var(--color-text-muted)' }}>
            {dashboard.totalFarmers} farmers &middot; {dashboard.totalConsumers} consumers &middot; {dashboard.blockedUsers} blocked
          </small>
        </div>
        <div className="stat-card accent">
          <div className="stat-label">Pending Approvals</div>
          <div className="stat-value">{dashboard.pendingFarmers + dashboard.pendingProducts}</div>
          <small style={{ color: 'var(--color-text-muted)' }}>
            {dashboard.pendingFarmers} farmers &middot; {dashboard.pendingProducts} products
          </small>
        </div>
        <div className="stat-card">
          <div className="stat-label">Orders</div>
          <div className="stat-value">{dashboard.totalOrders}</div>
          <small style={{ color: 'var(--color-text-muted)' }}>
            {dashboard.placedOrders} placed &middot; {dashboard.completedOrders} completed
          </small>
        </div>
        <div className="stat-card accent">
          <div className="stat-label">Gross Revenue</div>
          <div className="stat-value">{formatCurrency(dashboard.grossRevenue)}</div>
          <small style={{ color: 'var(--color-text-muted)' }}>
            Refunded: {formatCurrency(dashboard.totalRefunded)}
          </small>
        </div>
      </div>

      <div className="grid-3">
        <div className="card">
          <strong>Active Categories</strong>
          <div style={{ fontSize: '1.5rem', fontWeight: 800, color: 'var(--color-green-800)' }}>
            {dashboard.activeCategories}
          </div>
        </div>
        <div className="card">
          <strong>Visible Reviews</strong>
          <div style={{ fontSize: '1.5rem', fontWeight: 800, color: 'var(--color-green-800)' }}>
            {dashboard.visibleReviews}
          </div>
        </div>
        <div className="card">
          <strong>Open Complaints</strong>
          <div style={{ fontSize: '1.5rem', fontWeight: 800, color: 'var(--color-orange-700)' }}>
            {dashboard.openComplaints}
          </div>
        </div>
      </div>
    </div>
  );
}
