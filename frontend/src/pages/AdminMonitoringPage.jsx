import { useCallback, useEffect, useState } from 'react';
import apiClient, { extractApiError, formatCurrency, formatDateTime } from '../api/client';
import StatusBadge from '../components/StatusBadge';

export default function AdminMonitoringPage() {
  const [tab, setTab] = useState('users');
  const [users, setUsers] = useState([]);
  const [orders, setOrders] = useState([]);
  const [payments, setPayments] = useState([]);
  const [reviews, setReviews] = useState([]);
  const [complaints, setComplaints] = useState([]);
  const [complaintDrafts, setComplaintDrafts] = useState({});
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');

  const loadTab = useCallback(async () => {
    setErrorMsg('');
    try {
      if (tab === 'users') {
        const { data } = await apiClient.get('/admin/users', { params: { page: 0, size: 30 } });
        setUsers(data?.content || []);
      } else if (tab === 'orders') {
        const { data } = await apiClient.get('/admin/orders', { params: { page: 0, size: 30 } });
        setOrders(data?.content || []);
      } else if (tab === 'payments') {
        const { data } = await apiClient.get('/admin/payments', { params: { page: 0, size: 30 } });
        setPayments(data?.content || []);
      } else if (tab === 'reviews') {
        const { data } = await apiClient.get('/admin/reviews', { params: { page: 0, size: 30 } });
        setReviews(data?.content || []);
      } else if (tab === 'complaints') {
        const { data } = await apiClient.get('/admin/complaints', { params: { page: 0, size: 30 } });
        setComplaints(data?.content || []);
      }
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not load monitoring records.').message);
    }
  }, [tab]);

  useEffect(() => {
    loadTab();
  }, [loadTab]);

  const toggleUserStatus = async (user) => {
    const nextStatus = user.status === 'ACTIVE' ? 'BLOCKED' : 'ACTIVE';
    try {
      await apiClient.patch(`/admin/users/${user.id}/status`, { status: nextStatus });
      setStatusMsg(`User ${user.email} is now ${nextStatus}.`);
      loadTab();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not update user status.').message);
    }
  };

  const markCodCollected = async (paymentId) => {
    try {
      await apiClient.patch(`/admin/payments/${paymentId}/cod-collected`);
      setStatusMsg('Marked COD payment as collected.');
      loadTab();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not mark COD collected.').message);
    }
  };

  const toggleReviewVisibility = async (review) => {
    const nextStatus = review.status === 'VISIBLE' ? 'HIDDEN' : 'VISIBLE';
    try {
      await apiClient.patch(`/admin/reviews/${review.id}/visibility`, { status: nextStatus });
      setStatusMsg(`Review visibility changed to ${nextStatus}.`);
      loadTab();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not update review visibility.').message);
    }
  };

  const resolveComplaint = async (complaintId, targetStatus) => {
    try {
      const responseText = (complaintDrafts[complaintId] || '').trim() || 'Reviewed by AgriConnect admin team.';
      await apiClient.patch(`/admin/complaints/${complaintId}/resolve`, {
        status: targetStatus,
        adminResponse: responseText,
      });
      setStatusMsg(`Complaint updated to ${targetStatus}.`);
      loadTab();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not update complaint.').message);
    }
  };

  return (
    <div className="form-stack">
      <h1>Admin Monitoring &amp; Moderation</h1>

      <div className="tab-row" role="tablist" aria-label="Monitoring views">
        {['users', 'orders', 'payments', 'reviews', 'complaints'].map((key) => (
          <button
            key={key}
            type="button"
            role="tab"
            aria-selected={tab === key}
            className={`chip ${tab === key ? 'active' : ''}`}
            onClick={() => {
              setStatusMsg('');
              setTab(key);
            }}
          >
            {key.toUpperCase()}
          </button>
        ))}
      </div>

      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      {tab === 'users' && (
        <section className="card table-container">
          <h2 id="mon-users">Users</h2>
          <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="mon-users">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">Name</th>
                  <th scope="col">Email</th>
                  <th scope="col">Role</th>
                  <th scope="col">Status</th>
                  <th scope="col">Action</th>
                </tr>
              </thead>
              <tbody>
                {users.map((u) => (
                  <tr key={u.id}>
                    <th scope="row" data-label="Name">{u.fullName}</th>
                    <td data-label="Email">{u.email}</td>
                    <td data-label="Role">{u.role}</td>
                    <td data-label="Status"><StatusBadge status={u.status} /></td>
                    <td data-label="Action">
                      {u.role !== 'ADMIN' && (
                        <button type="button" className="btn btn-outline btn-sm" onClick={() => toggleUserStatus(u)}>
                          {u.status === 'ACTIVE' ? 'Block' : 'Unblock'}
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      {tab === 'orders' && (
        <section className="card table-container">
          <h2 id="mon-orders">All Orders</h2>
          <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="mon-orders">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">Order #</th>
                  <th scope="col">Date</th>
                  <th scope="col">Payment</th>
                  <th scope="col">Status</th>
                  <th scope="col">Total</th>
                </tr>
              </thead>
              <tbody>
                {orders.map((o) => (
                  <tr key={o.id}>
                    <th scope="row" data-label="Order #">{o.orderNumber}</th>
                    <td data-label="Date">{formatDateTime(o.createdAt)}</td>
                    <td data-label="Payment">{o.paymentMethod}</td>
                    <td data-label="Status"><StatusBadge status={o.status} /></td>
                    <td data-label="Total">{formatCurrency(o.totalAmount)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      {tab === 'payments' && (
        <section className="card table-container">
          <h2 id="mon-payments">Payments</h2>
          <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="mon-payments">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">Order #</th>
                  <th scope="col">Method</th>
                  <th scope="col">Amount</th>
                  <th scope="col">Status</th>
                  <th scope="col">Action</th>
                </tr>
              </thead>
              <tbody>
                {payments.map((p) => (
                  <tr key={p.id}>
                    <th scope="row" data-label="Order #">{p.orderNumber}</th>
                    <td data-label="Method">{p.paymentMethod}</td>
                    <td data-label="Amount">{formatCurrency(p.amount)}</td>
                    <td data-label="Status"><StatusBadge status={p.status} /></td>
                    <td data-label="Action">
                      {p.paymentMethod === 'COD' && p.status === 'INITIATED' && (
                        <button type="button" className="btn btn-primary btn-sm" onClick={() => markCodCollected(p.id)}>
                          Mark Collected
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      {tab === 'reviews' && (
        <section className="card">
          <h2>Product Reviews</h2>
          {reviews.length === 0 ? (
            <p style={{ margin: 0 }}>No reviews recorded yet.</p>
          ) : (
            <div className="form-stack">
              {reviews.map((r) => (
                <div key={r.id} style={{ paddingTop: '0.75rem', borderTop: '1px solid var(--color-border)' }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.5rem' }}>
                    <strong>{r.productName} — Rating {r.rating}/5 by {r.reviewerName}</strong>
                    <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
                      <StatusBadge status={r.status} />
                      <button type="button" className="btn btn-outline btn-sm" onClick={() => toggleReviewVisibility(r)}>
                        {r.status === 'VISIBLE' ? 'Hide' : 'Show'}
                      </button>
                    </div>
                  </div>
                  {r.comment && <p style={{ marginBlock: '0.35rem 0' }}>{r.comment}</p>}
                </div>
              ))}
            </div>
          )}
        </section>
      )}

      {tab === 'complaints' && (
        <section className="card">
          <h2>Customer Complaints</h2>
          {complaints.length === 0 ? (
            <p style={{ margin: 0 }}>No complaints submitted.</p>
          ) : (
            <div className="form-stack">
              {complaints.map((c) => (
                <div key={c.id} style={{ paddingTop: '0.75rem', borderTop: '1px solid var(--color-border)' }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.5rem' }}>
                    <strong>{c.subject} ({c.customerName})</strong>
                    <StatusBadge status={c.status} />
                  </div>
                  <p style={{ marginBlock: '0.35rem' }}>{c.description}</p>
                  <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', alignItems: 'center' }}>
                    <input
                      type="text"
                      className="form-input"
                      style={{ flex: '1 1 220px' }}
                      placeholder="Admin response"
                      value={complaintDrafts[c.id] ?? c.adminResponse ?? ''}
                      onChange={(e) => setComplaintDrafts((p) => ({ ...p, [c.id]: e.target.value }))}
                    />
                    <button type="button" className="btn btn-primary btn-sm" onClick={() => resolveComplaint(c.id, 'RESOLVED')}>
                      Resolve
                    </button>
                    <button type="button" className="btn btn-outline btn-sm" onClick={() => resolveComplaint(c.id, 'CLOSED')}>
                      Close
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>
      )}
    </div>
  );
}
