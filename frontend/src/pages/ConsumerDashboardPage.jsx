import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient, { extractApiError, formatCurrency, formatDateTime } from '../api/client';
import StatusBadge from '../components/StatusBadge';

export default function ConsumerDashboardPage() {
  const [dashboard, setDashboard] = useState(null);
  const [loading, setLoading] = useState(true);
  const [errorMsg, setErrorMsg] = useState('');

  useEffect(() => {
    apiClient
      .get('/consumer/dashboard')
      .then((res) => setDashboard(res.data))
      .catch((err) => setErrorMsg(extractApiError(err, 'Could not load consumer dashboard.').message))
      .finally(() => setLoading(false));
  }, []);

  if (loading) return <p role="status">Loading your dashboard...</p>;
  if (errorMsg) return <div className="alert alert-error">{errorMsg}</div>;

  return (
    <div className="form-stack" style={{ gap: '1.5rem' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '1rem' }}>
        <div>
          <h1 style={{ marginBottom: '0.2rem' }}>Consumer Dashboard</h1>
          <p style={{ margin: 0, color: 'var(--color-text-muted)' }}>
            Track recent orders, saved items, and delivery addresses.
          </p>
        </div>
        <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
          <Link to="/" className="btn btn-primary">
            Browse Products
          </Link>
          <Link to="/consumer/checkout" className="btn btn-accent">
            Go to Checkout
          </Link>
        </div>
      </div>

      <div className="grid-4">
        <div className="stat-card">
          <div className="stat-label">Total Orders</div>
          <div className="stat-value">{dashboard.totalOrders}</div>
        </div>
        <div className="stat-card accent">
          <div className="stat-label">Active Orders</div>
          <div className="stat-value">{dashboard.activeOrders}</div>
        </div>
        <div className="stat-card">
          <div className="stat-label">Total Spent</div>
          <div className="stat-value">{formatCurrency(dashboard.totalSpent)}</div>
        </div>
        <div className="stat-card accent">
          <div className="stat-label">Open Complaints</div>
          <div className="stat-value">{dashboard.openComplaints}</div>
        </div>
      </div>

      <div className="grid-3">
        <Link to="/consumer/cart" className="card" style={{ textDecoration: 'none', color: 'inherit' }}>
          <strong>Cart Items</strong>
          <div style={{ fontSize: '1.4rem', fontWeight: 800, color: 'var(--color-green-800)' }}>
            {dashboard.cartItemCount}
          </div>
          <span style={{ fontSize: '0.85rem', color: 'var(--color-text-muted)' }}>Manage cart &amp; quantities</span>
        </Link>
        <Link to="/consumer/wishlist" className="card" style={{ textDecoration: 'none', color: 'inherit' }}>
          <strong>Wishlist Items</strong>
          <div style={{ fontSize: '1.4rem', fontWeight: 800, color: 'var(--color-orange-700)' }}>
            {dashboard.wishlistItemCount}
          </div>
          <span style={{ fontSize: '0.85rem', color: 'var(--color-text-muted)' }}>Saved farm products</span>
        </Link>
        <Link to="/consumer/profile" className="card" style={{ textDecoration: 'none', color: 'inherit' }}>
          <strong>Saved Addresses</strong>
          <div style={{ fontSize: '1.4rem', fontWeight: 800, color: 'var(--color-green-800)' }}>
            {dashboard.savedAddressCount}
          </div>
          <span style={{ fontSize: '0.85rem', color: 'var(--color-text-muted)' }}>Manage profile &amp; addresses</span>
        </Link>
      </div>

      <section className="card table-container">
        <div className="card-header">
          <h2 id="recent-consumer-orders-heading" style={{ margin: 0 }}>
            Recent Orders
          </h2>
          <Link to="/consumer/orders" className="btn btn-outline btn-sm">
            View All Orders
          </Link>
        </div>

        {dashboard.recentOrders?.length === 0 ? (
          <p style={{ margin: 0 }}>You have not placed any orders yet.</p>
        ) : (
          <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="recent-consumer-orders-heading">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">Order #</th>
                  <th scope="col">Date</th>
                  <th scope="col">Payment</th>
                  <th scope="col">Status</th>
                  <th scope="col">Total</th>
                  <th scope="col">Actions</th>
                </tr>
              </thead>
              <tbody>
                {dashboard.recentOrders.map((order) => (
                  <tr key={order.id}>
                    <th scope="row" data-label="Order #">{order.orderNumber}</th>
                    <td data-label="Date">{formatDateTime(order.createdAt)}</td>
                    <td data-label="Payment">{order.paymentMethod}</td>
                    <td data-label="Status"><StatusBadge status={order.status} /></td>
                    <td data-label="Total">{formatCurrency(order.totalAmount)}</td>
                    <td data-label="Actions">
                      <Link to={`/consumer/orders/${order.id}`} className="btn btn-outline btn-sm">
                        Track
                      </Link>
                    </td>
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
