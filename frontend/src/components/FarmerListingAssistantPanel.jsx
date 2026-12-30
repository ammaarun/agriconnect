import { getListingQualityBadgeClass } from '../api/farmerIntelligence';

export default function FarmerListingAssistantPanel({
  analysis,
  loading,
  error,
  onApplyTextSuggestion,
  onApplyCategorySuggestion,
  onDismiss,
}) {
  if (!loading && !error && !analysis) {
    return null;
  }

  return (
    <div className="listing-assistant-box form-stack" aria-live="polite">
      <div className="inventory-subheader">
        <div>
          <strong>Product Listing Assistant (Advisory Preview)</strong>
          <small className="inventory-subnote" style={{ display: 'block' }}>
            Review all generated text before saving. No unverified certifications, origin, or nutrition claims are added.
          </small>
        </div>
        <div className="sales-trend-badges">
          {analysis && (
            <span className="badge badge-blue">
              Quality Score: {analysis.qualityScore}/100 ({analysis.qualityTier?.replaceAll('_', ' ')})
            </span>
          )}
          <button type="button" className="btn btn-ghost btn-sm" onClick={onDismiss}>
            Dismiss
          </button>
        </div>
      </div>

      {loading && (
        <p role="status" style={{ margin: 0, color: 'var(--color-text-muted)' }}>
          Auditing title, description, category, and listing quality...
        </p>
      )}

      {!loading && error && (
        <div className="alert alert-error" role="alert">
          {error}
        </div>
      )}

      {!loading && !error && analysis && (
        <>
          {analysis.qualityChecks?.length > 0 && (
            <ul className="inventory-alert-list">
              {analysis.qualityChecks.map((check, idx) => (
                <li key={`${check.field}-${idx}`} className="inventory-alert-item">
                  <span className={`badge ${getListingQualityBadgeClass(check.status)}`}>
                    {check.field}: {check.status}
                  </span>
                  <span className="inventory-alert-msg">{check.message}</span>
                </li>
              ))}
            </ul>
          )}

          <div className="listing-suggestion-preview form-stack">
            <div>
              <strong>Suggested Title:</strong> <span>{analysis.suggestedTitle}</span>
            </div>
            <div>
              <strong>Suggested Description:</strong>
              <p style={{ margin: '0.25rem 0 0', lineHeight: 1.5 }}>{analysis.suggestedDescription}</p>
            </div>
            {analysis.suggestedCategoryName && (
              <div>
                <strong>Category Check:</strong> {analysis.suggestedCategoryName} —{' '}
                <span className="inventory-subnote">{analysis.categorySuggestionReason}</span>
              </div>
            )}
            {analysis.suggestedKeywords?.length > 0 && (
              <div className="assistant-chip-list">
                <strong>Keywords:</strong>
                {analysis.suggestedKeywords.map((kw) => (
                  <span key={kw} className="badge badge-neutral">
                    {kw}
                  </span>
                ))}
              </div>
            )}
          </div>

          <div className="assistant-actions-row">
            <div className="sales-trend-badges">
              <button
                type="button"
                className="btn btn-primary btn-sm"
                onClick={() => onApplyTextSuggestion(analysis)}
              >
                Apply Title &amp; Description to Form
              </button>
              {analysis.suggestedCategoryId && (
                <button
                  type="button"
                  className="btn btn-outline btn-sm"
                  onClick={() => onApplyCategorySuggestion(analysis.suggestedCategoryId, analysis.suggestedCategoryName)}
                >
                  Apply Category ({analysis.suggestedCategoryName})
                </button>
              )}
            </div>
            <small className="inventory-subnote">
              Changes apply only to the draft form — click Save/Create to publish.
            </small>
          </div>
        </>
      )}
    </div>
  );
}
