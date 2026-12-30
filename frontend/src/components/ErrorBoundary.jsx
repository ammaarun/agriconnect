import React from 'react';

export function resolveFallbackState(hasError) {
  return hasError
    ? {
        title: 'Something went wrong',
        description: 'An unexpected display issue occurred. You can reload the page or return to the marketplace safely.',
      }
    : null;
}

export default class ErrorBoundary extends React.Component {
  constructor(props) {
    super(props);
    this.state = { hasError: false };
    this.handleReload = this.handleReload.bind(this);
    this.handleResetHome = this.handleResetHome.bind(this);
  }

  static getDerivedStateFromError() {
    return { hasError: true };
  }

  componentDidCatch() {
    // Avoid exposing stack traces or sensitive internal error context in the UI
  }

  handleReload() {
    if (typeof window !== 'undefined') {
      window.location.reload();
    }
  }

  handleResetHome() {
    this.setState({ hasError: false });
    if (typeof window !== 'undefined') {
      window.location.assign('/');
    }
  }

  render() {
    if (this.state.hasError) {
      const copy = resolveFallbackState(true);
      return (
        <main className="page-container" style={{ paddingBlock: '2rem' }}>
          <section className="card form-stack" role="alert" style={{ maxWidth: '520px', marginInline: 'auto' }}>
            <h1 style={{ margin: 0, fontSize: '1.35rem' }}>{copy.title}</h1>
            <p style={{ margin: 0, color: 'var(--color-text-muted)' }}>{copy.description}</p>
            <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap' }}>
              <button type="button" className="btn btn-primary" onClick={this.handleReload}>
                Reload Page
              </button>
              <button type="button" className="btn btn-outline" onClick={this.handleResetHome}>
                Back to Marketplace
              </button>
            </div>
          </section>
        </main>
      );
    }

    return this.props.children;
  }
}
