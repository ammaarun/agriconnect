import { useCallback, useEffect, useState } from 'react';
import apiClient, { extractApiError, formatCurrency } from '../api/client';
import StatusBadge from '../components/StatusBadge';

export default function AdminApprovalsPage() {
  const [farmers, setFarmers] = useState([]);
  const [products, setProducts] = useState([]);
  const [farmerStatus, setFarmerStatus] = useState('PENDING');
  const [productStatus, setProductStatus] = useState('PENDING');
  const [reasons, setReasons] = useState({});
  const [organicFlags, setOrganicFlags] = useState({});
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');

  const loadData = useCallback(async () => {
    try {
      const [fRes, pRes] = await Promise.all([
        apiClient.get('/admin/farmers', { params: { status: farmerStatus || undefined, page: 0, size: 30 } }),
        apiClient.get('/admin/products', { params: { status: productStatus || undefined, page: 0, size: 30 } }),
      ]);
      setFarmers(fRes.data?.content || []);
      setProducts(pRes.data?.content || []);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not load approval queues.').message);
    }
  }, [farmerStatus, productStatus]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const approveFarmer = async (id) => {
    setStatusMsg('');
    setErrorMsg('');
    try {
      await apiClient.patch(`/admin/farmers/${id}/approve`);
      setStatusMsg('Farmer approved.');
      loadData();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not approve farmer.').message);
    }
  };

  const rejectFarmer = async (id) => {
    setStatusMsg('');
    setErrorMsg('');
    try {
      await apiClient.patch(`/admin/farmers/${id}/reject`, {
        reason: (reasons[id] || '').trim() || 'Incomplete or invalid farm details',
      });
      setStatusMsg('Farmer rejected.');
      loadData();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not reject farmer.').message);
    }
  };

  const approveProduct = async (id) => {
    setStatusMsg('');
    setErrorMsg('');
    try {
      const organicVerified = Boolean(organicFlags[id]);
      await apiClient.patch(`/admin/products/${id}/approve`, null, { params: { organicVerified } });
      setStatusMsg('Product approved.');
      loadData();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not approve product.').message);
    }
  };

  const rejectProduct = async (id) => {
    setStatusMsg('');
    setErrorMsg('');
    try {
      await apiClient.patch(`/admin/products/${id}/reject`, {
        reason: (reasons[id] || '').trim() || 'Does not meet marketplace listing guidelines',
      });
      setStatusMsg('Product rejected.');
      loadData();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not reject product.').message);
    }
  };

  return (
    <div className="form-stack" style={{ gap: '1.5rem' }}>
      <h1>Farmer &amp; Product Approvals</h1>

      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      <section className="card">
        <div className="card-header">
          <h2 style={{ margin: 0 }}>Farmers ({farmers.length})</h2>
          <select
            aria-label="Filter farmers"
            className="form-select"
            style={{ width: 'auto' }}
            value={farmerStatus}
            onChange={(e) => setFarmerStatus(e.target.value)}
          >
            <option value="">All</option>
            <option value="PENDING">PENDING</option>
            <option value="APPROVED">APPROVED</option>
            <option value="REJECTED">REJECTED</option>
          </select>
        </div>

        <div className="form-stack">
          {farmers.length === 0 ? (
            <p style={{ margin: 0 }}>No farmers in this queue.</p>
          ) : (
            farmers.map((f) => (
              <div key={f.id} style={{ paddingTop: '0.75rem', borderTop: '1px solid var(--color-border)' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.5rem' }}>
                  <div>
                    <strong>{f.farmName}</strong> — {f.fullName} ({f.email})
                    <div style={{ fontSize: '0.86rem', color: 'var(--color-text-muted)' }}>
                      {f.city}, {f.state} &middot; Phone: {f.phone}
                    </div>
                  </div>
                  <StatusBadge status={f.approvalStatus} />
                </div>
                {f.approvalStatus === 'PENDING' && (
                  <div style={{ display: 'flex', gap: '0.5rem', marginTop: '0.5rem', flexWrap: 'wrap' }}>
                    <input
                      type="text"
                      className="form-input"
                      style={{ flex: '1 1 200px' }}
                      placeholder="Rejection reason (if rejecting)"
                      value={reasons[f.id] || ''}
                      onChange={(e) => setReasons((p) => ({ ...p, [f.id]: e.target.value }))}
                    />
                    <button type="button" className="btn btn-primary btn-sm" onClick={() => approveFarmer(f.id)}>
                      Approve
                    </button>
                    <button type="button" className="btn btn-danger btn-sm" onClick={() => rejectFarmer(f.id)}>
                      Reject
                    </button>
                  </div>
                )}
              </div>
            ))
          )}
        </div>
      </section>

      <section className="card">
        <div className="card-header">
          <h2 style={{ margin: 0 }}>Products ({products.length})</h2>
          <select
            aria-label="Filter products"
            className="form-select"
            style={{ width: 'auto' }}
            value={productStatus}
            onChange={(e) => setProductStatus(e.target.value)}
          >
            <option value="">All</option>
            <option value="PENDING">PENDING</option>
            <option value="APPROVED">APPROVED</option>
            <option value="REJECTED">REJECTED</option>
          </select>
        </div>

        <div className="form-stack">
          {products.length === 0 ? (
            <p style={{ margin: 0 }}>No products in this queue.</p>
          ) : (
            products.map((p) => (
              <div key={p.id} style={{ paddingTop: '0.75rem', borderTop: '1px solid var(--color-border)' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.5rem' }}>
                  <div>
                    <strong>{p.name}</strong> ({p.categoryName}) &middot; {formatCurrency(p.price)} / {p.unit}
                    <div style={{ fontSize: '0.86rem', color: 'var(--color-text-muted)' }}>
                      Farm: {p.farmName} &middot; Stock: {p.availableQuantity} &middot; Farming: {p.farmingType}
                    </div>
                  </div>
                  <StatusBadge status={p.approvalStatus} />
                </div>

                {p.approvalStatus === 'PENDING' && (
                  <div style={{ display: 'flex', gap: '0.6rem', marginTop: '0.5rem', flexWrap: 'wrap', alignItems: 'center' }}>
                    <label style={{ fontSize: '0.86rem', fontWeight: 600 }}>
                      <input
                        type="checkbox"
                        checked={Boolean(organicFlags[p.id])}
                        onChange={(e) => setOrganicFlags((prev) => ({ ...prev, [p.id]: e.target.checked }))}
                      />{' '}
                      Verify Organic
                    </label>
                    <input
                      type="text"
                      className="form-input"
                      style={{ flex: '1 1 200px' }}
                      placeholder="Rejection reason (if rejecting)"
                      value={reasons[p.id] || ''}
                      onChange={(e) => setReasons((prev) => ({ ...prev, [p.id]: e.target.value }))}
                    />
                    <button type="button" className="btn btn-primary btn-sm" onClick={() => approveProduct(p.id)}>
                      Approve
                    </button>
                    <button type="button" className="btn btn-danger btn-sm" onClick={() => rejectProduct(p.id)}>
                      Reject
                    </button>
                  </div>
                )}
              </div>
            ))
          )}
        </div>
      </section>
    </div>
  );
}
