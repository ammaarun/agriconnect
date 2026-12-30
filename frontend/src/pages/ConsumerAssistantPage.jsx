import { useCallback, useEffect, useState } from 'react';
import apiClient, { extractApiError, formatDateTime } from '../api/client';
import { useCart } from '../context/CartContext';
import FormField from '../components/FormField';
import ProductCard from '../components/ProductCard';

const QUICK_SHOPPING_PROMPTS = [
  'Suggest items for a fresh dinner basket',
  'Show organic vegetables under 200 rupees',
  'Find available produce from local farms',
  'Compare tomatoes and spinach options',
];

export default function ConsumerAssistantPage() {
  const { addToCart, addToWishlist } = useCart();
  const [prompt, setPrompt] = useState('');
  const [preferenceNote, setPreferenceNote] = useState('');
  const [savedContext, setSavedContext] = useState(null);
  const [contextForm, setContextForm] = useState({
    farmingPreference: 'ANY',
    budgetBand: 'STANDARD',
    preferredCategories: '',
    preferredUnits: '',
    qualityTags: '',
    note: '',
  });
  const [contextBusy, setContextBusy] = useState(false);
  const [result, setResult] = useState(null);
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [loading, setLoading] = useState(false);

  const loadContext = useCallback(async () => {
    try {
      const { data } = await apiClient.get('/consumer/assistant/context');
      setSavedContext(data);
      setContextForm({
        farmingPreference: data.farmingPreference || 'ANY',
        budgetBand: data.budgetBand || 'STANDARD',
        preferredCategories: (data.preferredCategories || []).join(', '),
        preferredUnits: (data.preferredUnits || []).join(', '),
        qualityTags: (data.qualityTags || []).join(', '),
        note: data.sanitizedNote || '',
      });
    } catch {
      // Keep assistant usable even if optional context endpoint is unavailable
    }
  }, []);

  useEffect(() => {
    loadContext();
  }, [loadContext]);

  const splitList = (raw) =>
    (raw || '')
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);

  const handleSaveContext = async (e) => {
    e.preventDefault();
    setStatusMsg('');
    setErrorMsg('');
    setContextBusy(true);
    try {
      const { data } = await apiClient.put('/consumer/assistant/context', {
        farmingPreference: contextForm.farmingPreference,
        budgetBand: contextForm.budgetBand,
        preferredCategories: splitList(contextForm.preferredCategories),
        preferredUnits: splitList(contextForm.preferredUnits),
        qualityTags: splitList(contextForm.qualityTags),
        note: contextForm.note.trim() || null,
      });
      setSavedContext(data);
      setStatusMsg(`Saved private shopping context (v${data.version}, expires ${formatDateTime(data.expiresAt)}).`);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not update saved shopping context.').message);
    } finally {
      setContextBusy(false);
    }
  };

  const handleClearContext = async () => {
    setStatusMsg('');
    setErrorMsg('');
    setContextBusy(true);
    try {
      const { data } = await apiClient.delete('/consumer/assistant/context');
      setSavedContext(data);
      setContextForm({
        farmingPreference: 'ANY',
        budgetBand: 'STANDARD',
        preferredCategories: '',
        preferredUnits: '',
        qualityTags: '',
        note: '',
      });
      setStatusMsg('Cleared saved shopping context and rotated session link.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not clear saved shopping context.').message);
    } finally {
      setContextBusy(false);
    }
  };

  const handleAsk = async (e) => {
    e.preventDefault();
    setStatusMsg('');
    setErrorMsg('');
    setLoading(true);
    try {
      const { data } = await apiClient.post('/consumer/assistant/ask', {
        prompt: prompt.trim(),
        preferenceNote: preferenceNote.trim() || null,
      });
      setResult(data);
      if (data.memorySaved) {
        setPreferenceNote('');
        loadContext();
      }
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not reach Meko Shopping Assistant.').message);
    } finally {
      setLoading(false);
    }
  };

  const handleAddToCart = async (productId) => {
    try {
      await addToCart(productId, 1);
      setStatusMsg('Added recommended product to your cart.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not add item to cart.').message);
    }
  };

  const handleAddToWishlist = async (productId) => {
    try {
      await addToWishlist(productId);
      setStatusMsg('Saved recommended product to wishlist.');
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not save item to wishlist.').message);
    }
  };

  return (
    <div className="form-stack" style={{ gap: '1.5rem' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem' }}>
        <div>
          <h1 style={{ marginBottom: '0.2rem' }}>Meko Context-Aware Shopping Assistant</h1>
          <p style={{ margin: 0, color: 'var(--color-text-muted)' }}>
            Combines your private PostgreSQL order/wishlist preferences with Meko shared seasonal supply context.
          </p>
        </div>
        <span className="badge badge-green">Privacy Guardrail Active (Zero PII to Meko)</span>
      </div>

      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      <section className="card form-stack">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.5rem' }}>
          <div>
            <h2 style={{ margin: 0 }}>Saved Shopping Context (Private PostgreSQL)</h2>
            <p style={{ margin: '0.2rem 0 0', color: 'var(--color-text-muted)', fontSize: '0.88rem' }}>
              Stored strictly in your account with automatic PII redaction and rolling expiry — never shared with other users.
            </p>
          </div>
          {savedContext?.hasSavedContext && (
            <span className="badge badge-green">
              v{savedContext.version} &middot; Expires {formatDateTime(savedContext.expiresAt)}
            </span>
          )}
        </div>
        <form onSubmit={handleSaveContext} className="form-stack">
          <div className="grid-3">
            <FormField
              label="Farming Preference"
              name="farmingPreference"
              as="select"
              value={contextForm.farmingPreference}
              onChange={(e) => setContextForm((p) => ({ ...p, farmingPreference: e.target.value }))}
            >
              <option value="ANY">Any Farming Practice</option>
              <option value="ORGANIC">Organic</option>
              <option value="NATURAL">Natural</option>
              <option value="CONVENTIONAL">Conventional</option>
            </FormField>
            <FormField
              label="Budget Band"
              name="budgetBand"
              as="select"
              value={contextForm.budgetBand}
              onChange={(e) => setContextForm((p) => ({ ...p, budgetBand: e.target.value }))}
            >
              <option value="VALUE">Value (Cost-Conscious)</option>
              <option value="STANDARD">Standard</option>
              <option value="PREMIUM">Premium Harvest</option>
            </FormField>
            <FormField
              label="Preferred Units (CSV)"
              name="preferredUnits"
              value={contextForm.preferredUnits}
              onChange={(e) => setContextForm((p) => ({ ...p, preferredUnits: e.target.value }))}
              placeholder="KG, GRAM, LITRE, PACKET, PIECE"
            />
          </div>
          <div className="grid-2">
            <FormField
              label="Preferred Categories (CSV)"
              name="preferredCategories"
              value={contextForm.preferredCategories}
              onChange={(e) => setContextForm((p) => ({ ...p, preferredCategories: e.target.value }))}
              placeholder="Fruits, Vegetables, Grains"
            />
            <FormField
              label="Quality Tags (CSV)"
              name="qualityTags"
              value={contextForm.qualityTags}
              onChange={(e) => setContextForm((p) => ({ ...p, qualityTags: e.target.value }))}
              placeholder="pesticide-free, fresh-harvest"
            />
          </div>
          <FormField
            label="Private Shopping Note"
            name="note"
            value={contextForm.note}
            onChange={(e) => setContextForm((p) => ({ ...p, note: e.target.value }))}
            placeholder="e.g. Weekly organic family fruit basket"
          />
          <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
            <button type="submit" className="btn btn-outline" disabled={contextBusy}>
              {contextBusy ? 'Saving...' : 'Save Context'}
            </button>
            {savedContext?.hasSavedContext && (
              <button type="button" className="btn btn-outline" onClick={handleClearContext} disabled={contextBusy}>
                Clear / Forget Context
              </button>
            )}
          </div>
        </form>
      </section>

      <section className="card">
        <form onSubmit={handleAsk} className="form-stack">
          <div>
            <div style={{ fontSize: '0.84rem', fontWeight: 700, marginBottom: '0.45rem', color: 'var(--color-text-muted)' }}>
              Quick Shopping Intents
            </div>
            <div style={{ display: 'flex', gap: '0.45rem', flexWrap: 'wrap' }}>
              {QUICK_SHOPPING_PROMPTS.map((sample) => (
                <button
                  key={sample}
                  type="button"
                  className="btn btn-outline btn-sm"
                  onClick={() => setPrompt(sample)}
                >
                  {sample}
                </button>
              ))}
            </div>
          </div>
          <FormField
            label="What are you looking for today?"
            name="prompt"
            value={prompt}
            onChange={(e) => setPrompt(e.target.value)}
            placeholder="e.g. Suggest organic tomatoes or millets for dinner"
            required
          />
          <FormField
            label="Remember a Shopping Preference (Optional, PII-Sanitized)"
            name="preferenceNote"
            value={preferenceNote}
            onChange={(e) => setPreferenceNote(e.target.value)}
            hint="Do not include personal details; any emails, phones, or addresses are automatically redacted before Meko storage"
            placeholder="e.g. Always prefer organic produce and seasonal millets"
          />
          <button type="submit" className="btn btn-primary" disabled={loading} style={{ alignSelf: 'flex-start' }}>
            {loading ? 'Searching Meko Context...' : 'Ask AgriConnect Assistant'}
          </button>
        </form>
      </section>

      {result && (
        <section className="form-stack">
          <div className="card">
            <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.5rem', marginBottom: '0.5rem' }}>
              <strong>Assistant Recommendation</strong>
              <div style={{ display: 'flex', gap: '0.4rem', flexWrap: 'wrap' }}>
                {result.detectedIntent && <span className="badge badge-blue">Intent: {result.detectedIntent}</span>}
                {result.piiSanitized && <span className="badge badge-green">PII Sanitized</span>}
                <span className="badge badge-green">Meko Datapack: {result.datapackId}</span>
              </div>
            </div>
            <p style={{ marginBottom: '0.75rem' }}>{result.reply}</p>
            {result.actionNotes?.length > 0 && (
              <div style={{ fontSize: '0.84rem', color: 'var(--color-text-muted)', marginBottom: '0.6rem' }}>
                <strong>Grounding &amp; Safety Notes:</strong>
                <ul style={{ margin: '0.25rem 0 0', paddingLeft: '1.1rem' }}>
                  {result.actionNotes.map((note, idx) => (
                    <li key={idx}>{note}</li>
                  ))}
                </ul>
              </div>
            )}
            {result.memorySaved && (
              <div className="alert alert-success" style={{ marginBottom: '0.6rem' }}>
                Saved to Meko memory: {result.memorySaved}
              </div>
            )}
            {result.postgresPreferences?.length > 0 && (
              <div style={{ fontSize: '0.88rem', color: 'var(--color-text-muted)', marginBottom: '0.5rem' }}>
                <strong>Private Preferences (PostgreSQL Only):</strong>
                <ul style={{ margin: '0.25rem 0 0', paddingLeft: '1.1rem' }}>
                  {result.postgresPreferences.map((pref, idx) => (
                    <li key={idx}>{pref}</li>
                  ))}
                </ul>
              </div>
            )}
            {result.knowledgeBaseHits?.length > 0 && (
              <div style={{ fontSize: '0.88rem', color: 'var(--color-text-muted)', marginBottom: '0.5rem' }}>
                <strong>Shared Meko Knowledge Base Context:</strong>
                <ul style={{ margin: '0.25rem 0 0', paddingLeft: '1.1rem' }}>
                  {result.knowledgeBaseHits.map((kb, idx) => (
                    <li key={idx}>{kb}</li>
                  ))}
                </ul>
              </div>
            )}
            {result.memoriesRecalled?.length > 0 && (
              <div style={{ fontSize: '0.88rem', color: 'var(--color-text-muted)' }}>
                <strong>Recalled from Meko (`context_search`):</strong>
                <ul style={{ margin: '0.25rem 0 0', paddingLeft: '1.1rem' }}>
                  {result.memoriesRecalled.map((mem, idx) => (
                    <li key={idx}>{mem}</li>
                  ))}
                </ul>
              </div>
            )}
          </div>

          {result.recommendedProducts?.length > 0 && (
            <div>
              <h2>Matched Marketplace Produce</h2>
              <div className="grid-4">
                {result.recommendedProducts.map((product) => (
                  <ProductCard
                    key={product.id}
                    product={product}
                    isConsumer
                    onAddToCart={handleAddToCart}
                    onAddToWishlist={handleAddToWishlist}
                  />
                ))}
              </div>
            </div>
          )}
        </section>
      )}
    </div>
  );
}
