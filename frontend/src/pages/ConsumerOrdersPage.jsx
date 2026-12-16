import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient, { extractApiError, formatCurrency, formatDateTime } from '../api/client';
import StatusBadge from '../components/StatusBadge';

export default function ConsumerOrdersPage() {
  const [ordersPage, setOrdersPage] = useState({ content: [], page: 0, totalPages: 0 });
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(true);
  const [errorMsg, setErrorMsg] = useState('');

  useEffect(() => {
    setLoading(true);
    apiClient
      .get('/consumer/orders', { params: { page, size: 10 } })
      .then((res) => setOrdersPage(res.data))
      .catch((err) => setErrorMsg(extractApiError(err, 'Could not load orders.').message))
      .finally(() => setLoading(false));
  }, [page]);

  return (
    <div className="form-stack">
      <h1 id="consumer-orders-title">My Orders</h1>

      {errorMsg && <div className="alert alert-error">{errorMsg}</div>}

      {loading ? (
        <p role="status">Loading orders...</p>
      ) : ordersPage.content.length === 0 ? (
        <div className="card">
          <p>You have no orders yet.</p>
          <Link to="/" className="btn btn-primary">Start Shopping</Link>
        </div>
      ) : (
        <div className="card table-container">
          <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="consumer-orders-title">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">Order #</th>
                  <th scope="col">Placed On</th>
                  <th scope="col">Shipments</th>
                  <th scope="col">Payment</th>
                  <th scope="col">Status</th>
                  <th scope="col">Total</th>
                  <th scope="col">Details</th>
                </tr>
              </thead>
              <tbody>
                {ordersPage.content.map((order) => (
                  <tr key={order.id}>
                    <th scope="row" data-label="Order #">{order.orderNumber}</th>
                    <td data-label="Placed On">{formatDateTime(order.createdAt)}</td>
                    <td data-label="Shipments">{order.shipmentCount} farm(s)</td>
                    <td data-label="Payment">{order.paymentMethod}</td>
                    <td data-label="Status"><StatusBadge status={order.status} /></td>
                    <td data-label="Total">{formatCurrency(order.totalAmount)}</td>
                    <td data-label="Details">
                      <Link to={`/consumer/orders/${order.id}`} className="btn btn-outline btn-sm">
                        View &amp; Track
                      </Link>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {ordersPage.totalPages > 1 && (
            <div className="pagination-row">
              <button
                type="button"
                className="btn btn-outline btn-sm"
                disabled={page === 0}
                onClick={() => setPage((p) => p - 1)}
              >
                Previous
              </button>
              <span>Page {ordersPage.page + 1} of {ordersPage.totalPages}</span>
              <button
                type="button"
                className="btn btn-outline btn-sm"
                disabled={page + 1 >= ordersPage.totalPages}
                onClick={() => setPage((p) => p + 1)}
              >
                Next
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
