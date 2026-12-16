import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import apiClient, { extractApiError, formatCurrency, formatDateTime } from '../api/client';
import StatusBadge from '../components/StatusBadge';
import FormField from '../components/FormField';

export default function OrderTrackingPage() {
  const { id } = useParams();
  const [tracking, setTracking] = useState(null);
  const [payments, setPayments] = useState([]);
  const [loading, setLoading] = useState(true);
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');

  const [cancelReason, setCancelReason] = useState('');
  const [reviewItem, setReviewItem] = useState(null);
  const [reviewForm, setReviewForm] = useState({ rating: 5, comment: '' });
  const [complaintForm, setComplaintForm] = useState({ subject: '', description: '' });

  const loadData = useCallback(async () => {
    setLoading(true);
    try {
      const [trackRes, payRes] = await Promise.all([
        apiClient.get(`/consumer/orders/${id}/tracking`),
        apiClient.get(`/consumer/payments/order/${id}`).catch(() => ({ data: [] })),
      ]);
      setTracking(trackRes.data);
      setPayments(payRes.data || []);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not load order tracking.').message);
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const handleCancelOrder = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    setStatusMsg('');
    try {
      await apiClient.post(`/consumer/orders/${id}/cancel`, { reason: cancelReason.trim() });
      setCancelReason('');
      setStatusMsg('Order cancelled and eligible stock/refund processed.');
      loadData();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Unable to cancel this order.').message);
    }
  };

  const handleSubmitReview = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    setStatusMsg('');
    try {
      await apiClient.post('/consumer/reviews', {
        orderItemId: reviewItem.id,
        rating: Number(reviewForm.rating),
        comment: reviewForm.comment.trim(),
      });
      setStatusMsg(`Review submitted for ${reviewItem.productName}.`);
      setReviewItem(null);
      setReviewForm({ rating: 5, comment: '' });
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not submit review.').message);
    }
  };

  const handleSubmitComplaint = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    setStatusMsg('');
    try {
      await apiClient.post('/consumer/complaints', {
        orderId: id,
        subject: complaintForm.subject.trim(),
        description: complaintForm.description.trim(),
      });
      setStatusMsg('Support complaint submitted. Admin will review it shortly.');
      setComplaintForm({ subject: '', description: '' });
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not submit complaint.').message);
    }
  };

  if (loading) return <p role="status">Loading order tracking...</p>;
  if (!tracking) return <div className="alert alert-error">{errorMsg || 'Order not found.'}</div>;

  const canCancel = ['PLACED', 'PAID'].includes(tracking.orderStatus);

  return (
    <div className="form-stack" style={{ gap: '1.5rem' }}>
      <div>
        <Link to="/consumer/orders" className="btn btn-ghost btn-sm">
          &larr; Back to Orders
        </Link>
      </div>

      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      <section className="card">
        <div className="card-header">
          <div>
            <h1 style={{ marginBottom: '0.2rem' }}>Order {tracking.orderNumber}</h1>
            <p style={{ margin: 0, color: 'var(--color-text-muted)' }}>
              Placed: {formatDateTime(tracking.placedAt)} &middot; Payment: {tracking.paymentMethod}
            </p>
          </div>
          <div style={{ textAlign: 'right' }}>
            <StatusBadge status={tracking.orderStatus} />
            <div style={{ fontWeight: 800, fontSize: '1.2rem', marginTop: '0.35rem' }}>
              {formatCurrency(tracking.totalAmount)}
            </div>
          </div>
        </div>

        {tracking.shippingAddress && (
          <p style={{ margin: 0, fontSize: '0.9rem' }}>
            <strong>Deliver to:</strong> {tracking.shippingAddress.name} ({tracking.shippingAddress.phone}) —{' '}
            {tracking.shippingAddress.addressLine1}, {tracking.shippingAddress.city}, {tracking.shippingAddress.state} -{' '}
            {tracking.shippingAddress.pincode}
          </p>
        )}

        {tracking.cancellationReason && (
          <div className="alert alert-info" style={{ marginTop: '0.85rem', marginBottom: 0 }}>
            <strong>Cancellation Reason:</strong> {tracking.cancellationReason}
          </div>
        )}
      </section>

      {payments.length > 0 && (
        <section className="card">
          <h2>Payment Records</h2>
          {payments.map((pay) => (
            <div key={pay.id} style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.5rem' }}>
              <span>
                {pay.paymentMethod} &middot; {formatCurrency(pay.amount)}
              </span>
              <StatusBadge status={pay.status} />
            </div>
          ))}
        </section>
      )}

      <section className="form-stack">
        <h2 style={{ marginBottom: 0 }}>Farm Shipments &amp; Tracking Timeline</h2>
        {tracking.shipments.map((shipment) => (
          <article key={shipment.farmerOrderId} className="card">
            <div className="card-header">
              <div>
                <h3 style={{ marginBottom: '0.15rem' }}>{shipment.farmName}</h3>
                <span style={{ fontSize: '0.86rem', color: 'var(--color-text-muted)' }}>
                  Shipment Total: {formatCurrency(shipment.totalAmount)}
                </span>
              </div>
              <StatusBadge status={shipment.currentStatus} />
            </div>

            {shipment.statusReason && (
              <p style={{ fontSize: '0.88rem', color: 'var(--color-orange-800)' }}>
                Note: {shipment.statusReason}
              </p>
            )}

            <ul style={{ paddingLeft: '1.1rem', marginBlock: '0.5rem' }}>
              {shipment.items.map((item) => (
                <li key={item.id} style={{ marginBottom: '0.4rem' }}>
                  {item.productName} &times; {item.quantity} {item.unit} ({formatCurrency(item.lineTotal)})
                  {shipment.currentStatus === 'DELIVERED' && (
                    <button
                      type="button"
                      className="btn btn-outline btn-sm"
                      style={{ marginLeft: '0.75rem' }}
                      onClick={() => setReviewItem(item)}
                    >
                      Write Review
                    </button>
                  )}
                </li>
              ))}
            </ul>

            <h4 style={{ marginTop: '0.9rem', marginBottom: '0.4rem' }}>Status History</h4>
            <ul style={{ margin: 0, paddingLeft: '1.1rem', fontSize: '0.86rem' }}>
              {shipment.timeline?.map((step) => (
                <li key={step.id}>
                  <strong>{step.status}</strong> — {formatDateTime(step.createdAt)}
                  {step.note ? ` (${step.note})` : ''}
                </li>
              ))}
            </ul>
          </article>
        ))}
      </section>

      {reviewItem && (
        <section className="card">
          <h2>Review {reviewItem.productName}</h2>
          <form onSubmit={handleSubmitReview} className="form-stack">
            <FormField
              label="Rating (1 to 5)"
              name="rating"
              as="select"
              value={reviewForm.rating}
              onChange={(e) => setReviewForm((prev) => ({ ...prev, rating: e.target.value }))}
            >
              <option value="5">5 - Excellent</option>
              <option value="4">4 - Good</option>
              <option value="3">3 - Average</option>
              <option value="2">2 - Below Average</option>
              <option value="1">1 - Poor</option>
            </FormField>
            <FormField
              label="Review Comment"
              name="comment"
              as="textarea"
              value={reviewForm.comment}
              onChange={(e) => setReviewForm((prev) => ({ ...prev, comment: e.target.value }))}
            />
            <div style={{ display: 'flex', gap: '0.5rem' }}>
              <button type="submit" className="btn btn-primary">Submit Review</button>
              <button type="button" className="btn btn-ghost" onClick={() => setReviewItem(null)}>Cancel</button>
            </div>
          </form>
        </section>
      )}

      <div className="grid-2">
        {canCancel && (
          <section className="card">
            <h2>Cancel Order</h2>
            <form onSubmit={handleCancelOrder} className="form-stack">
              <FormField
                label="Cancellation Reason"
                name="cancelReason"
                value={cancelReason}
                onChange={(e) => setCancelReason(e.target.value)}
                required
              />
              <button type="submit" className="btn btn-danger">
                Cancel This Order
              </button>
            </form>
          </section>
        )}

        <section className="card">
          <h2>Need Help? Raise a Complaint</h2>
          <form onSubmit={handleSubmitComplaint} className="form-stack">
            <FormField
              label="Subject"
              name="subject"
              value={complaintForm.subject}
              onChange={(e) => setComplaintForm((prev) => ({ ...prev, subject: e.target.value }))}
              required
            />
            <FormField
              label="Description"
              name="description"
              as="textarea"
              value={complaintForm.description}
              onChange={(e) => setComplaintForm((prev) => ({ ...prev, description: e.target.value }))}
              required
            />
            <button type="submit" className="btn btn-outline">
              Submit Complaint
            </button>
          </form>
        </section>
      </div>
    </div>
  );
}
