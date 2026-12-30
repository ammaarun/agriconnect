import { useState } from 'react';
import { extractApiError } from '../api/client';
import {
  askFarmerAssistant,
  FARMER_ASSISTANT_PROMPTS,
} from '../api/farmerIntelligence';

export default function FarmerAssistantPanel() {
  const [prompt, setPrompt] = useState('');
  const [response, setResponse] = useState(null);
  const [loading, setLoading] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');

  const submitQuestion = async (questionText) => {
    const trimmed = (questionText || '').trim();
    if (!trimmed || loading) {
      return;
    }
    setErrorMsg('');
    setLoading(true);
    try {
      const data = await askFarmerAssistant(trimmed);
      setResponse(data);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not reach the Farmer AI Assistant right now.').message);
    } finally {
      setLoading(false);
    }
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    submitQuestion(prompt);
  };

  const handleQuickPrompt = (q) => {
    setPrompt(q);
    submitQuestion(q);
  };

  return (
    <section
      id="farmer-ai-assistant"
      className="card form-stack intelligence-section"
      aria-labelledby="farmer-ai-assistant-heading"
    >
      <div className="card-header" style={{ marginBottom: 0 }}>
        <div>
          <h2 id="farmer-ai-assistant-heading" style={{ margin: 0 }}>
            Farmer AI Assistant
          </h2>
          <p className="intelligence-subtitle">
            Ask advisory questions grounded in your farm inventory, verified sales, and sanitized Meko marketplace context.
          </p>
        </div>
        <span className="badge badge-green">Advisory Only</span>
      </div>

      <div className="assistant-chip-list" role="group" aria-label="Suggested farmer questions">
        {FARMER_ASSISTANT_PROMPTS.map((q) => (
          <button
            key={q}
            type="button"
            className="btn btn-outline btn-sm assistant-chip"
            disabled={loading}
            onClick={() => handleQuickPrompt(q)}
          >
            {q}
          </button>
        ))}
      </div>

      <form onSubmit={handleSubmit} className="form-stack">
        <div className="form-field">
          <label htmlFor="farmer-assistant-prompt" className="form-label">
            Ask about your farm business
          </label>
          <textarea
            id="farmer-assistant-prompt"
            className="form-textarea"
            rows={2}
            maxLength={500}
            value={prompt}
            onChange={(e) => setPrompt(e.target.value)}
            placeholder="e.g. Which products should I restock this week, or why are certain items not receiving orders?"
            required
          />
        </div>
        <div className="assistant-actions-row">
          <button type="submit" className="btn btn-primary" disabled={loading || !prompt.trim()}>
            {loading ? 'Analyzing farm data...' : 'Ask Farm Assistant'}
          </button>
          <small className="inventory-subnote">
            Strict isolation: answers use only your farm&apos;s data and anonymized Meko demand signals.
          </small>
        </div>
      </form>

      {errorMsg && (
        <div className="alert alert-error" role="alert">
          {errorMsg}
        </div>
      )}

      {!response && !loading && !errorMsg && (
        <p className="intelligence-empty-state">
          Choose a quick question above or type your own to get actionable inventory, sales, and visibility advice.
        </p>
      )}

      {response && (
        <div className="assistant-reply-card form-stack" aria-live="polite">
          <div className="inventory-subheader">
            <strong>Assistant Guidance</strong>
            <div className="sales-trend-badges">
              <span className={`badge ${response.mekoConnected ? 'badge-green' : 'badge-neutral'}`}>
                {response.mekoConnected ? 'Meko Context Linked' : 'PostgreSQL Grounded'}
              </span>
              {response.isolatedScopeKey && (
                <span className="badge badge-blue">Scope: {response.isolatedScopeKey}</span>
              )}
              {response.geminiUsed && <span className="badge badge-green">Gemini Enhanced</span>}
            </div>
          </div>

          <p className="assistant-reply-text">{response.answer}</p>

          {response.recommendedActions?.length > 0 && (
            <div>
              <strong>Recommended Actions (Advisory)</strong>
              <ul className="assistant-bullet-list">
                {response.recommendedActions.map((action, idx) => (
                  <li key={idx}>{action}</li>
                ))}
              </ul>
            </div>
          )}

          {response.citedSignals?.length > 0 && (
            <div>
              <small className="inventory-subnote">
                <strong>Verified Data &amp; Context Used:</strong> {response.citedSignals.join(' · ')}
              </small>
            </div>
          )}
        </div>
      )}
    </section>
  );
}
