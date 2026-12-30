import { Link } from 'react-router-dom';
import { formatCurrency } from '../api/client';
import { computeMaxTrendRevenue, getActiveTrendPoints } from '../api/farmerIntelligence';
import StatusBadge from './StatusBadge';

function formatShortDay(isoDate) {
  if (!isoDate) return '';
  const parsed = new Date(`${isoDate}T00:00:00Z`);
  if (Number.isNaN(parsed.getTime())) return isoDate;
  return parsed.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', timeZone: 'UTC' });
}

export default function FarmerIntelligenceSection({ overview, loading, error }) {
  if (loading) {
    return (
      <section className="card" aria-busy="true">
        <h2 style={{ marginTop: 0 }}>Farmer Intelligence</h2>
        <p role="status" style={{ margin: 0, color: 'var(--color-text-muted)' }}>
          Analyzing inventory, orders, and verified payment records...
        </p>
      </section>
    );
  }

  if (error) {
    return (
      <section className="card">
        <h2 style={{ marginTop: 0 }}>Farmer Intelligence</h2>
        <div className="alert alert-error" role="alert">
          {error}
        </div>
      </section>
    );
  }

  if (!overview) {
    return null;
  }

  const inv = overview.inventory || {};
  const ord = overview.orders || {};
  const rev = overview.revenue || {};
  const bestProducts = overview.bestPerformingProducts || [];
  const trends = overview.recentSalesTrends || [];
  const activeTrendDays = getActiveTrendPoints(trends);
  const maxTrendRevenue = computeMaxTrendRevenue(trends);

  return (
    <section className="form-stack intelligence-section" aria-labelledby="farmer-intelligence-heading">
      <div className="card-header" style={{ marginBottom: 0 }}>
        <div>
          <h2 id="farmer-intelligence-heading" style={{ margin: 0 }}>
            Farmer Intelligence
          </h2>
          <p className="intelligence-subtitle">
            Real-time inventory health, verified payment revenue, product performance, and 14-day sales trends.
          </p>
        </div>
        <span className="badge badge-blue">Verified Analytics</span>
      </div>

      <div className="grid-4 intelligence-kpi-grid">
        <div className="stat-card">
          <div className="stat-label">Total Products Listed</div>
          <div className="stat-value">{inv.totalProductsListed ?? 0}</div>
          <small className="intelligence-kpi-meta">
            {inv.approvedProducts ?? 0} approved &middot; {inv.pendingProducts ?? 0} pending &middot;{' '}
            {inv.rejectedProducts ?? 0} rejected
          </small>
        </div>

        <div className="stat-card">
          <div className="stat-label">Available Inventory</div>
          <div className="stat-value">{Number(inv.totalAvailableUnits ?? 0).toFixed(2)}</div>
          <small className="intelligence-kpi-meta">
            {inv.inStockProducts ?? 0} healthy stock &middot; {inv.expiringSoonProducts ?? 0} expiring in 7d
          </small>
        </div>

        <div className="stat-card accent">
          <div className="stat-label">Low-Stock Products</div>
          <div className="stat-value">{inv.lowStockProducts ?? 0}</div>
          <small className="intelligence-kpi-meta">Active items with 1–5 units left</small>
        </div>

        <div className="stat-card accent">
          <div className="stat-label">Out-of-Stock Products</div>
          <div className="stat-value">{inv.outOfStockProducts ?? 0}</div>
          <small className="intelligence-kpi-meta">
            {(inv.outOfStockProducts ?? 0) > 0 ? (
              <Link to="/farmer/products">Update stock levels</Link>
            ) : (
              'All active listings in stock'
            )}
          </small>
        </div>
      </div>

      <div className="grid-4 intelligence-kpi-grid">
        <div className="stat-card">
          <div className="stat-label">Total Farm Orders</div>
          <div className="stat-value">{ord.totalOrders ?? 0}</div>
          <small className="intelligence-kpi-meta">
            {ord.pendingOrders ?? 0} pending &middot; {ord.inTransitOrders ?? 0} in transit &middot;{' '}
            {ord.completedOrders ?? 0} completed
          </small>
        </div>

        <div className="stat-card accent">
          <div className="stat-label">Pending / Cancelled</div>
          <div className="stat-value">{ord.pendingOrders ?? 0}</div>
          <small className="intelligence-kpi-meta">
            {ord.cancelledOrRejectedOrders ?? 0} rejected, cancelled, or returned
          </small>
        </div>

        <div className="stat-card">
          <div className="stat-label">Verified Completed Revenue</div>
          <div className="stat-value">{formatCurrency(rev.verifiedCompletedRevenue)}</div>
          <small className="intelligence-kpi-meta">
            Delivered + Payment SUCCESS (net of refunds)
          </small>
        </div>

        <div className="stat-card accent">
          <div className="stat-label">Verified Paid vs Awaiting Settlement</div>
          <div className="stat-value">{formatCurrency(rev.totalVerifiedPaidRevenue)}</div>
          <small className="intelligence-kpi-meta">
            Awaiting COD/payment: {formatCurrency(rev.pendingSettlementRevenue)} &middot; Refunds:{' '}
            {formatCurrency(rev.refundedAmount)}
          </small>
        </div>
      </div>

      <div className="grid-2 intelligence-split-grid">
        <div className="card table-container">
          <div className="card-header">
            <div>
              <h3 id="best-products-heading" style={{ margin: 0 }}>
                Best-Performing Products
              </h3>
              <small style={{ color: 'var(--color-text-muted)' }}>
                Ranked by verified paid revenue and non-cancelled units sold
              </small>
            </div>
            <Link to="/farmer/products" className="btn btn-outline btn-sm">
              Products
            </Link>
          </div>

          {bestProducts.length === 0 ? (
            <p className="intelligence-empty-state">
              No product sales recorded yet. Once customers place orders for your products, top-performing items will appear here.
            </p>
          ) : (
            <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="best-products-heading">
              <table className="data-table">
                <thead>
                  <tr>
                    <th scope="col">Product</th>
                    <th scope="col">Orders</th>
                    <th scope="col">Units Sold</th>
                    <th scope="col">Verified Paid</th>
                    <th scope="col">Stock Left</th>
                    <th scope="col">Status</th>
                  </tr>
                </thead>
                <tbody>
                  {bestProducts.map((item) => (
                    <tr key={item.productId}>
                      <th scope="row" data-label="Product">
                        {item.productName}
                      </th>
                      <td data-label="Orders">{item.orderCount}</td>
                      <td data-label="Units Sold">
                        {item.unitsSold} {item.unit}
                      </td>
                      <td data-label="Verified Paid">{formatCurrency(item.verifiedPaidRevenue)}</td>
                      <td data-label="Stock Left">
                        {item.availableQuantity} {item.unit}
                      </td>
                      <td data-label="Status">
                        <StatusBadge status={item.approvalStatus} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div className="card">
          <div className="card-header">
            <div>
              <h3 id="sales-trends-heading" style={{ margin: 0 }}>
                Recent Sales Trends (14 Days)
              </h3>
              <small style={{ color: 'var(--color-text-muted)' }}>
                Verified paid vs awaiting settlement (cancelled/rejected excluded)
              </small>
            </div>
            <Link to="/farmer/orders" className="btn btn-outline btn-sm">
              Orders
            </Link>
          </div>

          {!overview.hasSalesHistory || activeTrendDays.length === 0 ? (
            <p className="intelligence-empty-state">
              No non-cancelled orders in the last 14 days. Sales trends will populate automatically as new orders arrive.
            </p>
          ) : (
            <div className="form-stack">
              <div className="intelligence-trend-bars" role="img" aria-label="14-day sales activity bar chart">
                {trends.map((point) => {
                  const total =
                    Number(point.verifiedPaidRevenue || 0) + Number(point.pendingSettlementRevenue || 0);
                  const heightPct = maxTrendRevenue > 0 ? Math.max(total > 0 ? 10 : 0, Math.round((total / maxTrendRevenue) * 100)) : 0;
                  return (
                    <div
                      key={point.date}
                      className="intelligence-bar-col"
                      title={`${formatShortDay(point.date)}: ${point.orderCount} order(s), Verified ${formatCurrency(point.verifiedPaidRevenue)}`}
                    >
                      <div className="intelligence-bar-track">
                        <div className="intelligence-bar-fill" style={{ height: `${heightPct}%` }} />
                      </div>
                      <span className="intelligence-bar-label">{formatShortDay(point.date).split(' ')[0]}</span>
                    </div>
                  );
                })}
              </div>

              <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="sales-trends-heading">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th scope="col">Date (UTC)</th>
                      <th scope="col">Orders</th>
                      <th scope="col">Units</th>
                      <th scope="col">Verified Paid</th>
                      <th scope="col">Pending Settlement</th>
                    </tr>
                  </thead>
                  <tbody>
                    {activeTrendDays
                      .slice()
                      .reverse()
                      .slice(0, 7)
                      .map((point) => (
                        <tr key={point.date}>
                          <th scope="row" data-label="Date (UTC)">
                            {formatShortDay(point.date)}
                          </th>
                          <td data-label="Orders">{point.orderCount}</td>
                          <td data-label="Units">{point.unitsSold}</td>
                          <td data-label="Verified Paid">{formatCurrency(point.verifiedPaidRevenue)}</td>
                          <td data-label="Pending Settlement">{formatCurrency(point.pendingSettlementRevenue)}</td>
                        </tr>
                      ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}
        </div>
      </div>
    </section>
  );
}
