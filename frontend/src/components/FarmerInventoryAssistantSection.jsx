import { useState } from 'react';
import { formatDateTime } from '../api/client';
import { buildRestockDraft, getHealthBadgeClass } from '../api/farmerIntelligence';

const WINDOW_OPTIONS = [7, 30, 60, 90];

function severityBadgeClass(severity) {
  if (severity === 'CRITICAL') return 'badge-red';
  if (severity === 'WARNING') return 'badge-orange';
  return 'badge-blue';
}

export default function FarmerInventoryAssistantSection({
  insights,
  windowDays,
  onWindowChange,
  loading,
  error,
  onPrepareRestock,
}) {
  const [onlyRestockNeeded, setOnlyRestockNeeded] = useState(false);

  const summary = insights?.summary || {};
  const alerts = insights?.alerts || [];
  const trend = insights?.movementTrend || {};
  const allProducts = insights?.products || [];
  const visibleProducts = onlyRestockNeeded
    ? allProducts.filter((item) => item.restockRequired)
    : allProducts;

  return (
    <section
      id="smart-inventory-assistant"
      className="card form-stack intelligence-section"
      aria-labelledby="smart-inventory-heading"
    >
      <div className="card-header" style={{ marginBottom: 0 }}>
        <div>
          <h2 id="smart-inventory-heading" style={{ margin: 0 }}>
            Smart Inventory Assistant
          </h2>
          <p className="intelligence-subtitle">
            Advisory stock health, historical inventory movement, and demand-based restock suggestions. Stock never updates without your explicit approval.
          </p>
        </div>
        <div className="inventory-window-control">
          <label htmlFor="inventory-window-select" className="inventory-window-label">
            Analysis Window
          </label>
          <select
            id="inventory-window-select"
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
          Analyzing inventory health and historical demand...
        </p>
      )}

      {!loading && error && (
        <div className="alert alert-error" role="alert">
          {error}
        </div>
      )}

      {!loading && !error && insights && (
        <>
          <div className="grid-4 intelligence-kpi-grid">
            <div className="stat-card">
              <div className="stat-label">Healthy Stock</div>
              <div className="stat-value">{summary.healthyCount ?? 0}</div>
              <small className="intelligence-kpi-meta">
                of {summary.totalActiveProducts ?? 0} active listings
              </small>
            </div>
            <div className="stat-card accent">
              <div className="stat-label">Needs Restocking</div>
              <div className="stat-value">{summary.restockRequiredCount ?? 0}</div>
              <small className="intelligence-kpi-meta">
                {summary.outOfStockCount ?? 0} out of stock &middot; {summary.lowStockCount ?? 0} low stock
              </small>
            </div>
            <div className="stat-card accent">
              <div className="stat-label">Expiring Soon (7d)</div>
              <div className="stat-value">{summary.expiringSoonCount ?? 0}</div>
              <small className="intelligence-kpi-meta">
                {summary.watchCount ?? 0} high-demand watch item(s)
              </small>
            </div>
            <div className="stat-card">
              <div className="stat-label">{windowDays}d Stock Movement</div>
              <div className="stat-value">{trend.totalTransactionsInWindow ?? 0}</div>
              <small className="intelligence-kpi-meta">
                +{trend.unitsAddedInWindow ?? 0} added &middot; -{trend.unitsSoldInWindow ?? 0} sold &middot; +
                {trend.unitsRestoredInWindow ?? 0} restored
              </small>
            </div>
          </div>

          <div className="inventory-alerts-box">
            <div className="inventory-subheader">
              <h3 style={{ margin: 0 }}>Low-Stock &amp; Out-of-Stock Notifications</h3>
              <span className="badge badge-neutral">{alerts.length} alert(s)</span>
            </div>
            {alerts.length === 0 ? (
              <p className="intelligence-empty-state">
                No urgent low-stock, out-of-stock, or expiry alerts right now.
              </p>
            ) : (
              <ul className="inventory-alert-list">
                {alerts.map((alert, idx) => (
                  <li key={`${alert.productId}-${alert.type}-${idx}`} className="inventory-alert-item">
                    <span className={`badge ${severityBadgeClass(alert.severity)}`}>
                      {alert.type.replaceAll('_', ' ')}
                    </span>
                    <span className="inventory-alert-msg">{alert.message}</span>
                  </li>
                ))}
              </ul>
            )}
          </div>

          <div className="inventory-subheader">
            <div>
              <h3 id="inventory-health-table-heading" style={{ margin: 0 }}>
                Actual Inventory vs. Estimated Demand Recommendations
              </h3>
              <small style={{ color: 'var(--color-text-muted)' }}>
                <strong>Actual Stock</strong> reflects live PostgreSQL inventory. <strong>Estimated</strong> fields appear only when historical demand has at least 2 qualifying orders.
              </small>
            </div>
            <label className="inventory-filter-toggle">
              <input
                type="checkbox"
                checked={onlyRestockNeeded}
                onChange={(e) => setOnlyRestockNeeded(e.target.checked)}
              />
              <span>Show restock required only</span>
            </label>
          </div>

          {visibleProducts.length === 0 ? (
            <p className="intelligence-empty-state">
              {allProducts.length === 0
                ? 'No active products found. Add your first product below to unlock inventory insights.'
                : 'No products currently require restocking.'}
            </p>
          ) : (
            <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="inventory-health-table-heading">
              <table className="data-table">
                <thead>
                  <tr>
                    <th scope="col">Product</th>
                    <th scope="col">Health</th>
                    <th scope="col">Actual Stock</th>
                    <th scope="col">{windowDays}d Demand (Historical)</th>
                    <th scope="col">Estimated Cover &amp; Restock</th>
                    <th scope="col">Farmer Action</th>
                  </tr>
                </thead>
                <tbody>
                  {visibleProducts.map((item) => (
                    <tr key={item.productId}>
                      <th scope="row" data-label="Product">
                        <div>{item.productName}</div>
                        <small style={{ color: 'var(--color-text-muted)', fontWeight: 400 }}>
                          {item.categoryName}
                          {item.expiryDate ? ` · Exp ${item.expiryDate}` : ''}
                        </small>
                      </th>
                      <td data-label="Health">
                        <span className={`badge ${getHealthBadgeClass(item.healthStatus)}`}>
                          {item.healthStatus.replaceAll('_', ' ')}
                        </span>
                      </td>
                      <td data-label="Actual Stock">
                        <strong>
                          {item.actualAvailableQuantity} {item.unit}
                        </strong>
                        <div className="inventory-subnote">
                          Net {windowDays}d tx: {item.netTxChangeInWindow}
                          {item.lastMovementAt ? ` · ${formatDateTime(item.lastMovementAt)}` : ''}
                        </div>
                      </td>
                      <td data-label={`${windowDays}d Demand`}>
                        {item.unitsSoldInWindow} {item.unit} ({item.orderCountInWindow} orders)
                      </td>
                      <td data-label="Estimated Cover & Restock">
                        {item.sufficientDemandData ? (
                          <div>
                            <span className="badge badge-blue">ESTIMATED</span>{' '}
                            <strong>
                              {item.estimatedDaysOfStockLeft}d cover ({item.estimatedDailyDemand}/{item.unit}/day)
                            </strong>
                            <div className="inventory-subnote">
                              {Number(item.suggestedRestockQuantity) > 0
                                ? `Suggested restock: +${item.suggestedRestockQuantity} ${item.unit}`
                                : 'No restock needed for 14d cover'}
                            </div>
                          </div>
                        ) : (
                          <span className="inventory-subnote">{item.advisoryReason}</span>
                        )}
                      </td>
                      <td data-label="Farmer Action">
                        <button
                          type="button"
                          className="btn btn-outline btn-sm"
                          onClick={() => onPrepareRestock(buildRestockDraft(item, windowDays))}
                        >
                          {item.sufficientDemandData && Number(item.suggestedRestockQuantity) > 0
                            ? `Review +${item.suggestedRestockQuantity}`
                            : 'Review Stock'}
                        </button>
                      </td>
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
