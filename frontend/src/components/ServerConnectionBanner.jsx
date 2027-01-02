import { BACKEND_WARMUP_STATUS } from '../utils/backendWarmup.js';

export default function ServerConnectionBanner({ status, message, readyMessage, onRetry }) {
  if (!message || status === BACKEND_WARMUP_STATUS.IDLE) {
    return null;
  }

  if (status === BACKEND_WARMUP_STATUS.READY) {
    return (
      <div className="alert alert-success server-status-banner" role="status" aria-live="polite">
        <span className="server-status-text">{readyMessage || message}</span>
      </div>
    );
  }

  if (status === BACKEND_WARMUP_STATUS.UNAVAILABLE) {
    return (
      <div className="alert alert-error server-status-banner" role="alert">
        <div className="server-status-row">
          <span className="server-status-text">{message}</span>
          {typeof onRetry === 'function' && (
            <button type="button" className="btn btn-outline btn-sm" onClick={onRetry}>
              Retry Connection
            </button>
          )}
        </div>
      </div>
    );
  }

  const isSlow = status === BACKEND_WARMUP_STATUS.SLOW;

  return (
    <div
      className="alert alert-info server-status-banner"
      {...(isSlow ? { role: 'status', 'aria-live': 'polite' } : {})}
    >
      <div className="server-status-stack">
        <span className="server-status-text">{message}</span>
        <progress className="server-progress" aria-label={message} />
      </div>
    </div>
  );
}
