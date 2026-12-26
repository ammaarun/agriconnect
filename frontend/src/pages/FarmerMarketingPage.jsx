import { useCallback, useEffect, useState } from 'react';
import apiClient, { extractApiError, formatCurrency, formatDateTime } from '../api/client';
import FormField from '../components/FormField';
import StatusBadge from '../components/StatusBadge';

export default function FarmerMarketingPage() {
  const [mekoStatus, setMekoStatus] = useState(null);
  const [demandInsights, setDemandInsights] = useState(null);
  const [farmContext, setFarmContext] = useState(null);
  const [contextForm, setContextForm] = useState({
    targetSegmentHint: '',
    maxAcceptableDiscountPct: '',
    seasonalFocus: '',
    surplusCategories: '',
    autoApplyDemandBrief: true,
    note: '',
  });
  const [contextBusy, setContextBusy] = useState(false);
  const [products, setProducts] = useState([]);
  const [campaigns, setCampaigns] = useState([]);
  const [form, setForm] = useState({ targetProductId: '', objective: '', audienceHint: '' });
  const [outcomes, setOutcomes] = useState({});
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const loadAll = useCallback(async () => {
    try {
      const [statusRes, insightsRes, contextRes, prodRes, campRes] = await Promise.all([
        apiClient.get('/farmer/marketing/status'),
        apiClient.get('/farmer/marketing/demand-insights'),
        apiClient.get('/farmer/marketing/context'),
        apiClient.get('/farmer/products', { params: { page: 0, size: 50 } }),
        apiClient.get('/farmer/marketing/campaigns'),
      ]);
      setMekoStatus(statusRes.data);
      setDemandInsights(insightsRes.data);
      const ctx = contextRes.data;
      setFarmContext(ctx);
      if (ctx) {
        setContextForm({
          targetSegmentHint: ctx.targetSegmentHint || '',
          maxAcceptableDiscountPct: ctx.maxAcceptableDiscountPct ?? '',
          seasonalFocus: ctx.seasonalFocus || '',
          surplusCategories: (ctx.surplusCategories || []).join(', '),
          autoApplyDemandBrief: ctx.autoApplyDemandBrief !== false,
          note: ctx.sanitizedNote || '',
        });
      }
      const prodList = prodRes.data?.content || [];
      setProducts(prodList);
      setCampaigns(campRes.data || []);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not load Agentic Marketing Studio.').message);
    }
  }, []);

  const handleSaveFarmContext = async (e) => {
    e.preventDefault();
    setStatusMsg('');
    setErrorMsg('');
    setContextBusy(true);
    try {
      const { data } = await apiClient.put('/farmer/marketing/context', {
        targetSegmentHint: contextForm.targetSegmentHint.trim() || null,
        maxAcceptableDiscountPct:
          contextForm.maxAcceptableDiscountPct === '' ? null : Number(contextForm.maxAcceptableDiscountPct),
        seasonalFocus: contextForm.seasonalFocus.trim() || null,
        surplusCategories: (contextForm.surplusCategories || '')
          .split(',')
          .map((s) => s.trim())
          .filter(Boolean),
        autoApplyDemandBrief: Boolean(contextForm.autoApplyDemandBrief),
        note: contextForm.note.trim() || null,
      });
      setFarmContext(data);
      setStatusMsg(`Updated farm marketing context (scope ${data.opaqueAgentKey}, v${data.version}).`);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not update farm context preferences.').message);
    } finally {
      setContextBusy(false);
    }
  };

  const handleResetFarmContext = async () => {
    setStatusMsg('');
    setErrorMsg('');
    setContextBusy(true);
    try {
      const { data } = await apiClient.delete('/farmer/marketing/context');
      setFarmContext(data);
      setStatusMsg(`Expired prior farm memories and rotated isolated scope key to ${data.opaqueAgentKey}.`);
      loadAll();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not reset farm context.').message);
    } finally {
      setContextBusy(false);
    }
  };

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  const handleUseInsight = (signal) => {
    setForm((prev) => ({
      ...prev,
      objective: `Meet ${signal.demandStrength.toLowerCase()} consumer demand for ${signal.categoryName} (${signal.farmingType})`,
      audienceHint: `${signal.farmingType === 'ORGANIC' ? 'Organic-seeking' : 'Fresh-produce'} ${signal.categoryName} buyers`,
    }));
    setStatusMsg(`Loaded anonymized demand insight for ${signal.categoryName} into the campaign form.`);
  };

  const handleGenerate = async (e) => {
    e.preventDefault();
    setStatusMsg('');
    setErrorMsg('');
    setSubmitting(true);
    try {
      const { data } = await apiClient.post('/farmer/marketing/campaigns/generate', {
        targetProductId: form.targetProductId || null,
        objective: form.objective.trim(),
        audienceHint: form.audienceHint.trim() || null,
      });
      setForm((prev) => ({ ...prev, objective: '', audienceHint: '' }));
      setStatusMsg(`Generated Marketing Cycle ${data.cycleNumber} via Meko datapack ${data.mekoDatapackId}.`);
      loadAll();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not generate campaign. Check Meko API connection.').message);
    } finally {
      setSubmitting(false);
    }
  };

  const handleRecordOutcome = async (campaignId) => {
    const draft = outcomes[campaignId] || { conversionsCount: '0', revenueImpact: '0.00', outcomeNotes: '' };
    setStatusMsg('');
    setErrorMsg('');
    try {
      await apiClient.post(`/farmer/marketing/campaigns/${campaignId}/outcome`, {
        conversionsCount: Number(draft.conversionsCount || 0),
        revenueImpact: Number(draft.revenueImpact || 0),
        outcomeNotes: (draft.outcomeNotes || '').trim(),
      });
      setStatusMsg('Outcome saved to Meko memory! Future campaign cycles will learn from this result.');
      loadAll();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not save campaign outcome.').message);
    }
  };

  return (
    <div className="form-stack" style={{ gap: '1.5rem' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem' }}>
        <div>
          <h1 style={{ marginBottom: '0.2rem' }}>Agentic Marketing Studio (Meko Context Bridge)</h1>
          <p style={{ margin: 0, color: 'var(--color-text-muted)' }}>
            Retrieves sanitized consumer demand context via Meko and coordinates Research, Copywriting, and Learning agents.
          </p>
        </div>
        {mekoStatus && (
          <span className={`badge ${mekoStatus.connected ? 'badge-green' : 'badge-orange'}`}>
            {mekoStatus.connected
              ? `Meko Connected (${mekoStatus.datapackCount} datapacks, ${mekoStatus.toolCount} MCP tools)`
              : mekoStatus.configured
                ? 'Meko Configured (Check connection)'
                : 'Meko Key Missing'}
          </span>
        )}
      </div>

      {mekoStatus && !mekoStatus.connected && (
        <div className="alert alert-info">
          <strong>Meko Status ({mekoStatus.mcpUrl}):</strong> {mekoStatus.message}
        </div>
      )}
      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      {farmContext && (
        <section className="card form-stack">
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.5rem' }}>
            <div>
              <h2 style={{ margin: 0 }}>Structured Farm Context &amp; Inventory Readiness</h2>
              <p style={{ margin: '0.2rem 0 0', color: 'var(--color-text-muted)', fontSize: '0.88rem' }}>
                Region: {farmContext.coarseRegion} &middot; Approved Listings: {farmContext.activeApprovedProductCount} &middot; Low Stock: {farmContext.lowStockProductCount} &middot; Expiring (7d): {farmContext.expiringSoonProductCount}
              </p>
            </div>
            <div style={{ display: 'flex', gap: '0.4rem', flexWrap: 'wrap' }}>
              <span className="badge badge-green">Isolated Scope: {farmContext.opaqueAgentKey}</span>
              <span className="badge badge-orange">v{farmContext.version} &middot; Exp {formatDateTime(farmContext.expiresAt)}</span>
            </div>
          </div>

          <form onSubmit={handleSaveFarmContext} className="form-stack">
            <div className="grid-3">
              <FormField
                label="Default Target Segment"
                name="targetSegmentHint"
                value={contextForm.targetSegmentHint}
                onChange={(e) => setContextForm((p) => ({ ...p, targetSegmentHint: e.target.value }))}
                placeholder="e.g. Weekend organic households"
              />
              <FormField
                label="Max Discount Cap (%)"
                name="maxAcceptableDiscountPct"
                type="number"
                value={contextForm.maxAcceptableDiscountPct}
                onChange={(e) => setContextForm((p) => ({ ...p, maxAcceptableDiscountPct: e.target.value }))}
                placeholder="e.g. 10"
              />
              <FormField
                label="Seasonal Harvest Focus"
                name="seasonalFocus"
                value={contextForm.seasonalFocus}
                onChange={(e) => setContextForm((p) => ({ ...p, seasonalFocus: e.target.value }))}
                placeholder="e.g. Early summer orchard harvest"
              />
            </div>
            <div className="grid-2">
              <FormField
                label="Surplus Categories (CSV)"
                name="surplusCategories"
                value={contextForm.surplusCategories}
                onChange={(e) => setContextForm((p) => ({ ...p, surplusCategories: e.target.value }))}
                placeholder="Fruits, Leafy Greens"
              />
              <FormField
                label="Sanitized Agronomy / Margin Note"
                name="note"
                value={contextForm.note}
                onChange={(e) => setContextForm((p) => ({ ...p, note: e.target.value }))}
                placeholder="e.g. Prioritize weekend harvest bundles"
              />
            </div>
            <label style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', fontSize: '0.9rem' }}>
              <input
                type="checkbox"
                checked={contextForm.autoApplyDemandBrief}
                onChange={(e) => setContextForm((p) => ({ ...p, autoApplyDemandBrief: e.target.checked }))}
              />
              Automatically incorporate approved shared Marketplace Demand Briefs into Campaign Generation
            </label>
            <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
              <button type="submit" className="btn btn-outline" disabled={contextBusy}>
                {contextBusy ? 'Saving...' : 'Save Farm Context'}
              </button>
              <button type="button" className="btn btn-outline" onClick={handleResetFarmContext} disabled={contextBusy}>
                Expire &amp; Rotate Farm Memory
              </button>
            </div>
          </form>
        </section>
      )}

      {demandInsights && (
        <section className="card form-stack">
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.5rem' }}>
            <h2 style={{ margin: 0 }}>Shared Consumer Demand Context (Privacy-Filtered)</h2>
            <div style={{ display: 'flex', gap: '0.4rem', flexWrap: 'wrap' }}>
              {demandInsights.privacyFiltered && <span className="badge badge-green">Zero Consumer PII</span>}
              {demandInsights.farmerDatapackId && (
                <span className="badge badge-green">Datapack: {demandInsights.farmerDatapackId}</span>
              )}
            </div>
          </div>

          {demandInsights.mekoKnowledgeBaseHits?.length > 0 && (
            <div className="alert alert-info" style={{ marginBottom: 0 }}>
              <strong>Meko Knowledge Base (`context_search`):</strong>
              <ul style={{ margin: '0.35rem 0 0', paddingLeft: '1.1rem' }}>
                {demandInsights.mekoKnowledgeBaseHits.map((hit, idx) => (
                  <li key={idx}>{hit}</li>
                ))}
              </ul>
            </div>
          )}

          {demandInsights.lowStockAlerts?.length > 0 && (
            <div className="alert alert-warning" style={{ marginBottom: 0 }}>
              <strong>Farm Low-Stock Alerts:</strong> {demandInsights.lowStockAlerts.join(' · ')}
            </div>
          )}

          {demandInsights.demandSignals?.length > 0 ? (
            <div className="grid-2">
              {demandInsights.demandSignals.slice(0, 4).map((sig, idx) => (
                <div key={idx} className="card" style={{ padding: '0.85rem' }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.4rem' }}>
                    <strong>{sig.categoryName} ({sig.farmingType})</strong>
                    <span className={`badge ${sig.demandStrength === 'HIGH' ? 'badge-green' : 'badge-orange'}`}>
                      {sig.demandStrength}
                    </span>
                  </div>
                  <div style={{ fontSize: '0.84rem', color: 'var(--color-text-muted)', margin: '0.35rem 0' }}>
                    Orders: {sig.orderCount} &middot; Cart: {sig.cartCount} &middot; Wishlist: {sig.wishlistCount} &middot; Active: {sig.activeProductCount}
                  </div>
                  <p style={{ fontSize: '0.86rem', margin: '0 0 0.5rem' }}>{sig.recommendation}</p>
                  <button
                    type="button"
                    className="btn btn-outline btn-sm"
                    onClick={() => handleUseInsight(sig)}
                  >
                    Use in Campaign
                  </button>
                </div>
              ))}
            </div>
          ) : (
            <p style={{ margin: 0, color: 'var(--color-text-muted)' }}>
              No aggregated demand rows yet. Once consumers browse, wishlist, or order, sanitized demand briefs appear here.
            </p>
          )}
        </section>
      )}

      <section className="card">
        <h2>Launch Next Marketing Cycle (Cycle {campaigns.length + 1})</h2>
        <form onSubmit={handleGenerate} className="form-stack">
          <div className="grid-2">
            <FormField
              label="Target Product (Optional)"
              name="targetProductId"
              as="select"
              value={form.targetProductId}
              onChange={(e) => setForm((p) => ({ ...p, targetProductId: e.target.value }))}
            >
              <option value="">Auto-select approved farm product</option>
              {products.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.name} ({formatCurrency(p.price)} / {p.unit})
                </option>
              ))}
            </FormField>
            <FormField
              label="Audience Segment Hint (Optional)"
              name="audienceHint"
              value={form.audienceHint}
              onChange={(e) => setForm((p) => ({ ...p, audienceHint: e.target.value }))}
              placeholder="e.g. Weekend organic families"
            />
          </div>

          <FormField
            label="Campaign Objective"
            name="objective"
            value={form.objective}
            onChange={(e) => setForm((p) => ({ ...p, objective: e.target.value }))}
            hint="Describe what you want to achieve (e.g., Boost weekend tomato orders while protecting margin)"
            required
          />

          <button type="submit" className="btn btn-primary" disabled={submitting} style={{ alignSelf: 'flex-start' }}>
            {submitting ? 'Running Meko Agents...' : 'Generate Campaign Cycle'}
          </button>
        </form>
      </section>

      <section className="form-stack">
        <h2 style={{ marginBottom: 0 }}>Campaign Cycles &amp; Meko Decision Traces ({campaigns.length})</h2>
        {campaigns.length === 0 ? (
          <div className="card">
            <p style={{ margin: 0 }}>
              No marketing cycles generated yet. Create Cycle 1 above, record an outcome, then run Cycle 2 to see Meko self-learning in action.
            </p>
          </div>
        ) : (
          campaigns.map((c) => {
            const draft = outcomes[c.id] || { conversionsCount: '12', revenueImpact: '2400', outcomeNotes: '' };
            return (
              <article key={c.id} className="card form-stack">
                <div className="card-header" style={{ marginBottom: 0 }}>
                  <div>
                    <h3 style={{ marginBottom: '0.2rem' }}>{c.campaignTitle}</h3>
                    <small style={{ color: 'var(--color-text-muted)' }}>
                      Cycle {c.cycleNumber} &middot; Meko Datapack: <code>{c.mekoDatapackId}</code> &middot;{' '}
                      {formatDateTime(c.createdAt)}
                    </small>
                  </div>
                  <div style={{ display: 'flex', gap: '0.4rem', alignItems: 'center' }}>
                    <span className="badge badge-orange">{c.recommendedDiscountPct}% Offer</span>
                    <StatusBadge status={c.status} />
                  </div>
                </div>

                <div>
                  <strong>Target Segment:</strong> {c.targetSegment}
                </div>
                <div className="alert alert-info" style={{ marginBottom: 0 }}>
                  <strong>Promotional Copy:</strong> {c.promoMessage}
                </div>
                <div style={{ fontSize: '0.88rem' }}>
                  <strong>Meko Context &amp; Learnings Recalled:</strong> {c.mekoLearningsUsed}
                </div>
                <div style={{ fontSize: '0.85rem', color: 'var(--color-text-muted)' }}>
                  <strong>Multi-Agent Decision Trace:</strong> {c.decisionTrace}
                </div>

                {c.status === 'COMPLETED' ? (
                  <div className="alert alert-success" style={{ marginBottom: 0 }}>
                    <strong>Recorded Outcome:</strong> {c.conversionsCount} conversions &middot;{' '}
                    {formatCurrency(c.revenueImpact)} revenue — {c.outcomeNotes}
                  </div>
                ) : (
                  <div style={{ paddingTop: '0.75rem', borderTop: '1px solid var(--color-border)' }}>
                    <strong>Record Cycle {c.cycleNumber} Outcome (Feeds Meko Learning for Cycle {c.cycleNumber + 1})</strong>
                    <div className="grid-3" style={{ marginTop: '0.5rem' }}>
                      <FormField
                        label="Conversions"
                        name={`conv-${c.id}`}
                        type="number"
                        min="0"
                        value={draft.conversionsCount}
                        onChange={(e) =>
                          setOutcomes((p) => ({ ...p, [c.id]: { ...draft, conversionsCount: e.target.value } }))
                        }
                      />
                      <FormField
                        label="Revenue Impact (INR)"
                        name={`rev-${c.id}`}
                        type="number"
                        min="0"
                        step="0.01"
                        value={draft.revenueImpact}
                        onChange={(e) =>
                          setOutcomes((p) => ({ ...p, [c.id]: { ...draft, revenueImpact: e.target.value } }))
                        }
                      />
                      <FormField
                        label="Key Learning / Feedback"
                        name={`note-${c.id}`}
                        value={draft.outcomeNotes}
                        onChange={(e) =>
                          setOutcomes((p) => ({ ...p, [c.id]: { ...draft, outcomeNotes: e.target.value } }))
                        }
                        placeholder="e.g. Customers responded strongly to family bundles, sensitive to price above INR 80"
                      />
                    </div>
                    <button
                      type="button"
                      className="btn btn-accent btn-sm"
                      style={{ marginTop: '0.6rem' }}
                      onClick={() => handleRecordOutcome(c.id)}
                    >
                      Save Outcome to Meko Memory
                    </button>
                  </div>
                )}
              </article>
            );
          })
        )}
      </section>
    </div>
  );
}
