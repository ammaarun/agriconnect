import { useState } from 'react';
import apiClient, { extractApiError } from '../api/client';
import { useCart } from '../context/CartContext';
import FormField from '../components/FormField';
import ProductCard from '../components/ProductCard';

export default function ConsumerAssistantPage() {
  const { addToCart, addToWishlist } = useCart();
  const [prompt, setPrompt] = useState('');
  const [preferenceNote, setPreferenceNote] = useState('');
  const [result, setResult] = useState(null);
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [loading, setLoading] = useState(false);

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

      <section className="card">
        <form onSubmit={handleAsk} className="form-stack">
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
                {result.piiSanitized && <span className="badge badge-green">PII Sanitized</span>}
                <span className="badge badge-green">Meko Datapack: {result.datapackId}</span>
              </div>
            </div>
            <p style={{ marginBottom: '0.75rem' }}>{result.reply}</p>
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
