import { useState } from 'react';
import { formatCurrency } from '../api/client';
import {
  getPerformanceTierBadgeClass,
  getTrendDirectionBadgeClass,
} from '../api/farmerIntelligence';

const WINDOW_OPTIONS = [7, 30, 60, 90];
const PERIOD_TABS = [
  { id: 'DAILY', label: 'Daily (14d)' },
  { id: 'WEEKLY', label: 'Weekly (8w)' },
  { id: 'MONTHLY', label: 'Monthly (6m)' },
];

export default function FarmerSalesInsightsSection({
  analytics,
  windowDays,
  onWindowChange,
  loading,
  error,
}) {
  const [periodTab, setPeriodTab] = useState('DAILY');
  const [productView, setProductView] = useState('COMPARISON');

  const totals = analytics?.totals || {};
  const trendAssessment = analytics?.trendAssessment || {};
  const periodRows =
    periodTab === 'WEEKLY'
      ? analytics?.weeklySummaries || []
      : periodTab === 'MONTHLY'
        ? analytics?.monthlySummaries || []
        : analytics?.dailySummaries || [];

  const maxPeriodRevenue = periodRows.reduce((max, row) => {
    const val = Number(row.verifiedPaidRevenue || 0) + Number(row.pendingSettlementRevenue || 0);
    return val > max ? val : max;
  }, 0);

  const activePeriodRows = periodRows.filter((row) => Number(row.orderCount || 0) > 0);
  const bestSelling = analytics?.bestSellingProducts || [];
  const slowMoving = analytics?.slowMovingProducts || [];
  const comparisons = analytics?.productComparisons || [];

  return (
    <section
      id="sales-business-insights"
      className="card form-stack intelligence-section"
      aria-labelledby="sales-insights-heading"
    >
      <div className="card-header" style={{ marginBottom: 0 }}>
        <div>
          <h2 id="sales-insights-heading" style={{ margin: 0 }}>
            Sales &amp; Business Insights
          </h2>
          <p className="intelligence-subtitle">
            Verified payment revenue, daily/weekly/monthly trends, and best vs. slow-moving product performance. Cancelled, failed, and unpaid orders are never counted as completed revenue.
          </p>
        </div>
        <div className="inventory-window-control">
          <label htmlFor="sales-window-select" className="inventory-window-label">
            Product Window
          </label>
          <select
            id="sales-window-select"
            className="form-select inventory-window-select"
            value={windowDays}
            onChange={(e) => onWindowChange(Number(e.target.value))}
            disabled={loading}
          >
            {WINDOW_OPTIONS.map((days) => (
              <option key={days} value={days}>
                Last {days} days
              </option>
            ))}
          </select>
        </div>
      </div>

      {loading && (
        <p role="status" style={{ margin: 0, color: 'var(--color-text-muted)' }}>
          Computing verified sales and product performance insights...
        </p>
      )}

      {!loading && error && (
        <div className="alert alert-error" role="alert">
          {error}
        </div>
      )}

      {!loading && !error && analytics && (
        <>
          <div className="grid-4 intelligence-kpi-grid">
            <div className="stat-card">
              <div className="stat-label">Verified Completed ({windowDays}d)</div>
              <div className="stat-value">{formatCurrency(totals.verifiedCompletedRevenue)}</div>
              <small className="intelligence-kpi-meta">
                {totals.completedOrderCount ?? 0} delivered of {totals.qualifyingOrderCount ?? 0} qualifying orders
              </small>
            </div>

            <div className="stat-card">
              <div className="stat-label">Total Verified Paid ({windowDays}d)</div>
              <div className="stat-value">{formatCurrency(totals.totalVerifiedPaidRevenue)}</div>
              <small className="intelligence-kpi-meta">
                {totals.verifiedPaidOrderCount ?? 0} paid orders &middot; Avg{' '}
                {formatCurrency(totals.averageVerifiedOrderValue)}
              </small>
            </div>

            <div className="stat-card accent">
              <div className="stat-label">Awaiting COD / Settlement</div>
              <div className="stat-value">{formatCurrency(totals.pendingSettlementRevenue)}</div>
              <small className="intelligence-kpi-meta">
                Refunds deducted: {formatCurrency(totals.refundedAmount)}
              </small>
            </div>

            <div className="stat-card accent">
              <div className="stat-label">Excluded Cancelled / Failed</div>
              <div className="stat-value">
                {(totals.excludedCancelledOrRejectedCount ?? 0) + (totals.failedPaymentOrderCount ?? 0)}
              </div>
              <small className="intelligence-kpi-meta">
                {totals.excludedCancelledOrRejectedCount ?? 0} cancelled/rejected &middot;{' '}
                {totals.failedPaymentOrderCount ?? 0} failed payment
              </small>
            </div>
          </div>

          <div className="inventory-alerts-box">
            <div className="inventory-subheader">
              <div className="sales-trend-badges">
                <strong>Order &amp; Revenue Trend:</strong>
                <span className={`badge ${getTrendDirectionBadgeClass(trendAssessment.revenueTrendDirection)}`}>
                  Revenue: {(trendAssessment.revenueTrendDirection || 'INSUFFICIENT_DATA').replaceAll('_', ' ')}
                </span>
                <span className={`badge ${getTrendDirectionBadgeClass(trendAssessment.orderTrendDirection)}`}>
                  Orders: {(trendAssessment.orderTrendDirection || 'INSUFFICIENT_DATA').replaceAll('_', ' ')}
                </span>
              </div>
              <div className="sales-tab-group" role="tablist" aria-label="Sales summary period">
                {PERIOD_TABS.map((tab) => (
                  <button
                    key={tab.id}
                    type="button"
                    role="tab"
                    aria-selected={periodTab === tab.id}
                    className={`btn btn-sm ${periodTab === tab.id ? 'btn-primary' : 'btn-outline'}`}
                    onClick={() => setPeriodTab(tab.id)}
                  >
                    {tab.label}
                  </button>
                ))}
              </div>
            </div>
            <p className="inventory-subnote" style={{ marginTop: '0.45rem' }}>
              {trendAssessment.explanation}
            </p>
          </div>

          {activePeriodRows.length === 0 ? (
            <p className="intelligence-empty-state">
              No qualifying orders recorded in this {periodTab.toLowerCase()} range yet.
            </p>
          ) : (
            <div className="form-stack">
              <div
                className="sales-trend-bars"
                style={{ gridTemplateColumns: `repeat(${periodRows.length}, minmax(0, 1fr))` }}
                role="img"
                aria-label={`${periodTab.toLowerCase()} order and revenue trend bars`}
              >
                {periodRows.map((row) => {
                  const combined =
                    Number(row.verifiedPaidRevenue || 0) + Number(row.pendingSettlementRevenue || 0);
                  const pct =
                    maxPeriodRevenue > 0
                      ? Math.max(combined > 0 ? 10 : 0, Math.round((combined / maxPeriodRevenue) * 100))
                      : 0;
                  return (
                    <div
                      key={row.periodKey}
                      className="intelligence-bar-col"
                      title={`${row.label}: ${row.orderCount} order(s), Verified ${formatCurrency(row.verifiedPaidRevenue)}`}
                    >
                      <div className="intelligence-bar-track">
                        <div className="intelligence-bar-fill" style={{ height: `${pct}%` }} />
                      </div>
                      <span className="intelligence-bar-label">{row.label}</span>
                    </div>
                  );
                })}
              </div>

              <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="sales-insights-heading">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th scope="col">Period</th>
                      <th scope="col">Orders</th>
                      <th scope="col">Completed</th>
                      <th scope="col">Units Sold</th>
                      <th scope="col">Verified Paid</th>
                      <th scope="col">Verified Completed</th>
                      <th scope="col">Pending Settlement</th>
                    </tr>
                  </thead>
                  <tbody>
                    {activePeriodRows
                      .slice()
                      .reverse()
                      .map((row) => (
                        <tr key={row.periodKey}>
                          <th scope="row" data-label="Period">
                            {row.label}
                          </th>
                          <td data-label="Orders">{row.orderCount}</td>
                          <td data-label="Completed">{row.completedOrderCount}</td>
                          <td data-label="Units Sold">{row.unitsSold}</td>
                          <td data-label="Verified Paid">{formatCurrency(row.verifiedPaidRevenue)}</td>
                          <td data-label="Verified Completed">{formatCurrency(row.verifiedCompletedRevenue)}</td>
                          <td data-label="Pending Settlement">{formatCurrency(row.pendingSettlementRevenue)}</td>
                        </tr>
                      ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          <div className="inventory-subheader">
            <div>
              <h3 id="product-comparison-heading" style={{ margin: 0 }}>
                Product Performance Comparisons ({windowDays}d)
              </h3>
              <small style={{ color: 'var(--color-text-muted)' }}>
                Compare best-selling items and slow-moving products across verified revenue and units sold.
              </small>
            </div>
            <div className="sales-tab-group" role="tablist" aria-label="Product performance view">
              <button
                type="button"
                role="tab"
                aria-selected={productView === 'COMPARISON'}
                className={`btn btn-sm ${productView === 'COMPARISON' ? 'btn-primary' : 'btn-outline'}`}
                onClick={() => setProductView('COMPARISON')}
              >
                All ({comparisons.length})
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={productView === 'BEST'}
                className={`btn btn-sm ${productView === 'BEST' ? 'btn-primary' : 'btn-outline'}`}
                onClick={() => setProductView('BEST')}
              >
                Best-Selling ({bestSelling.length})
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={productView === 'SLOW'}
                className={`btn btn-sm ${productView === 'SLOW' ? 'btn-primary' : 'btn-outline'}`}
                onClick={() => setProductView('SLOW')}
              >
                Slow-Moving ({slowMoving.length})
              </button>
            </div>
          </div>

          {productView === 'SLOW' ? (
            slowMoving.length === 0 ? (
              <p className="intelligence-empty-state">
                All active products have steady order velocity in this window.
              </p>
            ) : (
              <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="product-comparison-heading">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th scope="col">Product</th>
                      <th scope="col">Category</th>
                      <th scope="col">Orders ({windowDays}d)</th>
                      <th scope="col">Units Sold</th>
                      <th scope="col">Current Stock</th>
                      <th scope="col">Observation</th>
                    </tr>
                  </thead>
                  <tbody>
                    {slowMoving.map((item) => (
                      <tr key={item.productId}>
                        <th scope="row" data-label="Product">
                          {item.productName}
                        </th>
                        <td data-label="Category">{item.categoryName}</td>
                        <td data-label={`Orders (${windowDays}d)`}>{item.qualifyingOrderCountInWindow}</td>
                        <td data-label="Units Sold">
                          {item.unitsSoldInWindow} {item.unit}
                        </td>
                        <td data-label="Current Stock">
                          {item.availableQuantity} {item.unit}
                        </td>
                        <td data-label="Observation">{item.reason}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )
          ) : (productView === 'BEST' ? bestSelling : comparisons).length === 0 ? (
            <p className="intelligence-empty-state">
              {productView === 'BEST'
                ? 'No qualifying product orders in this window yet.'
                : 'No products listed yet to compare.'}
            </p>
          ) : (
            <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="product-comparison-heading">
              <table className="data-table">
                <thead>
                  <tr>
                    <th scope="col">Product</th>
                    <th scope="col">Tier</th>
                    <th scope="col">Orders</th>
                    <th scope="col">Units Sold</th>
                    <th scope="col">Verified Paid</th>
                    <th scope="col">Share</th>
                    <th scope="col">Cancelled</th>
                  </tr>
                </thead>
                <tbody>
                  {(productView === 'BEST' ? bestSelling : comparisons).map((item) => (
                    <tr key={item.productId}>
                      <th scope="row" data-label="Product">
                        <div>{item.productName}</div>
                        <small style={{ color: 'var(--color-text-muted)', fontWeight: 400 }}>
                          {item.categoryName}
                        </small>
                      </th>
                      <td data-label="Tier">
                        <span className={`badge ${getPerformanceTierBadgeClass(item.performanceTier)}`}>
                          {item.performanceTier.replaceAll('_', ' ')}
                        </span>
                      </td>
                      <td data-label="Orders">{item.qualifyingOrderCount}</td>
                      <td data-label="Units Sold">
                        {item.unitsSold} {item.unit}
                      </td>
                      <td data-label="Verified Paid">{formatCurrency(item.verifiedPaidRevenue)}</td>
                      <td data-label="Share">{item.revenueSharePct}%</td>
                      <td data-label="Cancelled">{item.cancelledOrRejectedCount}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </>
      )}
    </section>
  );
}
