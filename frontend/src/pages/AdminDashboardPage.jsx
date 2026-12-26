import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient, { extractApiError, formatCurrency, formatDateTime } from '../api/client';

export default function AdminDashboardPage() {
  const [dashboard, setDashboard] = useState(null);
  const [bridgeReport, setBridgeReport] = useState(null);
  const [artifacts, setArtifacts] = useState([]);
  const [bridgeMsg, setBridgeMsg] = useState('');
  const [bridgeError, setBridgeError] = useState('');
  const [bridgeBusy, setBridgeBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [errorMsg, setErrorMsg] = useState('');

  const loadArtifacts = async () => {
    try {
      const { data } = await apiClient.get('/admin/context-bridge/artifacts');
      setArtifacts(data || []);
    } catch {
      // Optional artifact list
    }
  };

  useEffect(() => {
    apiClient
      .get('/admin/dashboard')
      .then((res) => {
        setDashboard(res.data);
        loadArtifacts();
      })
      .catch((err) => setErrorMsg(extractApiError(err, 'Could not load admin dashboard.').message))
      .finally(() => setLoading(false));
  }, []);

  const handlePreviewBridge = async () => {
    setBridgeMsg('');
    setBridgeError('');
    setBridgeBusy(true);
    try {
      const { data } = await apiClient.get('/admin/context-bridge/preview');
      setBridgeReport(data);
    } catch (err) {
      setBridgeError(extractApiError(err, 'Could not preview Meko Context Bridge.').message);
    } finally {
      setBridgeBusy(false);
    }
  };

  const handlePublishBridge = async () => {
    setBridgeMsg('');
    setBridgeError('');
    setBridgeBusy(true);
    try {
      const { data } = await apiClient.post('/admin/context-bridge/publish');
      setBridgeReport(data);
      const succeeded = data.publishSucceeded === true
        || (data.kbUploadStatus && !/NOT_CONFIGURED|UNCONFIGURED|FAILED|SKIPPED|EMPTY/i.test(data.kbUploadStatus));
      if (succeeded) {
        setBridgeMsg(
          data.idempotentReuse
            ? `Current brief already matches active Meko KB artifact (${data.kbUploadStatus}).`
            : `Published sanitized demand brief to Meko (${data.kbUploadStatus}).`,
        );
      } else {
        setBridgeError(`Meko publish did not succeed (${data.kbUploadStatus}): ${data.privacyNote || 'Check Meko configuration and datapack status.'}`);
      }
      loadArtifacts();
    } catch (err) {
      setBridgeError(extractApiError(err, 'Could not publish brief to Meko Knowledge Base.').message);
    } finally {
      setBridgeBusy(false);
    }
  };

  const handleExpireStale = async () => {
    setBridgeMsg('');
    setBridgeError('');
    setBridgeBusy(true);
    try {
      const { data } = await apiClient.post('/admin/context-bridge/expire-stale');
      setBridgeMsg(
        `Reconciled Meko artifacts: marked=${data.markedExpiredCount}, deleted=${data.confirmedDeletedCount}, failed=${data.failedDeleteCount}, purgedPrefs=${data.purgedPreferencesCount}.`,
      );
      loadArtifacts();
    } catch (err) {
      setBridgeError(extractApiError(err, 'Could not reconcile stale Meko artifacts.').message);
    } finally {
      setBridgeBusy(false);
    }
  };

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

      <section className="card form-stack">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem' }}>
          <div>
            <h2 style={{ margin: 0 }}>AgriConnect Context Bridge (Meko Governance)</h2>
            <p style={{ margin: '0.2rem 0 0', color: 'var(--color-text-muted)', fontSize: '0.9rem' }}>
              Aggregate anonymized consumer demand (zero PII) and publish approved insights into Meko for Farmer Agents.
            </p>
          </div>
          <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
            <button type="button" className="btn btn-outline" onClick={handlePreviewBridge} disabled={bridgeBusy}>
              Preview Sanitized Brief
            </button>
            <button type="button" className="btn btn-primary" onClick={handlePublishBridge} disabled={bridgeBusy}>
              {bridgeBusy ? 'Syncing Meko...' : 'Approve & Publish to Meko KB'}
            </button>
            <button type="button" className="btn btn-outline" onClick={handleExpireStale} disabled={bridgeBusy}>
              Expire / Reconcile Stale
            </button>
          </div>
        </div>

        {bridgeMsg && <div className="alert alert-success">{bridgeMsg}</div>}
        {bridgeError && <div className="alert alert-error">{bridgeError}</div>}

        {bridgeReport && (
          <div className="form-stack" style={{ gap: '0.75rem' }}>
            <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
              <span className="badge badge-green">
                PII Check: {bridgeReport.piiCheckPassed ? 'CLEAN (0 PII)' : `${bridgeReport.redactedFieldCount} Redacted`}
              </span>
              <span className="badge badge-orange">KB Status: {bridgeReport.kbUploadStatus}</span>
              {bridgeReport.idempotentReuse && <span className="badge badge-green">Idempotent Reuse</span>}
              {bridgeReport.farmerDatapackId && (
                <span className="badge badge-green">Farmer Datapack: {bridgeReport.farmerDatapackId}</span>
              )}
              {bridgeReport.consumerDatapackId && (
                <span className="badge badge-green">Consumer Datapack: {bridgeReport.consumerDatapackId}</span>
              )}
            </div>
            <pre style={{ margin: 0, padding: '0.85rem', background: 'var(--color-bg)', borderRadius: '8px', overflowX: 'auto', fontSize: '0.83rem' }}>
              {bridgeReport.sanitizedMarkdownBrief}
            </pre>
          </div>
        )}

        {artifacts.length > 0 && (
          <div style={{ fontSize: '0.86rem', color: 'var(--color-text-muted)' }}>
            <strong>Tracked Meko Context Artifacts ({artifacts.length})</strong>
            <div style={{ display: 'grid', gap: '0.4rem', marginTop: '0.4rem' }}>
              {artifacts.slice(0, 6).map((a) => (
                <div key={a.id} style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.4rem', padding: '0.45rem 0.65rem', background: 'var(--color-bg)', borderRadius: '6px' }}>
                  <span>
                    <code>{a.artifactKey}</code> ({a.artifactType} v{a.schemaVersion})
                  </span>
                  <span>
                    <span className={`badge ${a.status === 'ACTIVE' ? 'badge-green' : 'badge-orange'}`}>{a.status}</span>{' '}
                    {a.retryCount > 0 && `retries: ${a.retryCount} · `}
                    exp: {formatDateTime(a.expiresAt)}
                  </span>
                </div>
              ))}
            </div>
          </div>
        )}
      </section>
    </div>
  );
}
