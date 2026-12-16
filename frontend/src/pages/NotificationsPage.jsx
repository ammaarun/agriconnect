import { useCallback, useEffect, useState } from 'react';
import apiClient, { extractApiError, formatDateTime } from '../api/client';
import { useCart } from '../context/CartContext';

export default function NotificationsPage() {
  const { refreshCounts } = useCart();
  const [notificationsPage, setNotificationsPage] = useState({ content: [], page: 0, totalPages: 0 });
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [loading, setLoading] = useState(true);
  const [errorMsg, setErrorMsg] = useState('');

  const loadNotifications = useCallback(async () => {
    setLoading(true);
    try {
      const { data } = await apiClient.get('/notifications', {
        params: { unreadOnly: unreadOnly ? true : undefined, page: 0, size: 20 },
      });
      setNotificationsPage(data);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not load notifications.').message);
    } finally {
      setLoading(false);
    }
  }, [unreadOnly]);

  useEffect(() => {
    loadNotifications();
  }, [loadNotifications]);

  const markRead = async (id) => {
    await apiClient.patch(`/notifications/${id}/read`);
    await Promise.all([loadNotifications(), refreshCounts()]);
  };

  const markAllRead = async () => {
    await apiClient.patch('/notifications/read-all');
    await Promise.all([loadNotifications(), refreshCounts()]);
  };

  return (
    <div className="form-stack">
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem' }}>
        <h1 style={{ margin: 0 }}>Notifications</h1>
        <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
          <label style={{ fontSize: '0.9rem', fontWeight: 600 }}>
            <input
              type="checkbox"
              checked={unreadOnly}
              onChange={(e) => setUnreadOnly(e.target.checked)}
            />{' '}
            Unread only
          </label>
          <button type="button" className="btn btn-outline btn-sm" onClick={markAllRead}>
            Mark All Read
          </button>
        </div>
      </div>

      {errorMsg && <div className="alert alert-error">{errorMsg}</div>}

      {loading ? (
        <p role="status">Loading notifications...</p>
      ) : notificationsPage.content.length === 0 ? (
        <div className="card">
          <p style={{ margin: 0 }}>No notifications to show.</p>
        </div>
      ) : (
        <div className="form-stack">
          {notificationsPage.content.map((n) => (
            <article
              key={n.id}
              className="card"
              style={{ borderLeft: n.read ? '1px solid var(--color-border)' : '4px solid var(--color-orange-600)' }}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.75rem', flexWrap: 'wrap' }}>
                <strong>{n.title}</strong>
                {!n.read && (
                  <button type="button" className="btn btn-outline btn-sm" onClick={() => markRead(n.id)}>
                    Mark Read
                  </button>
                )}
              </div>
              <p style={{ marginBlock: '0.35rem' }}>{n.message}</p>
              <small style={{ color: 'var(--color-text-muted)' }}>
                {n.type} &middot; {formatDateTime(n.createdAt)}
              </small>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}
