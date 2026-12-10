import React from 'react';

interface ErrorBoundaryState {
  hasError: boolean;
}

interface ErrorBoundaryProps {
  children: React.ReactNode;
}

export default class ErrorBoundary extends React.Component<ErrorBoundaryProps, ErrorBoundaryState> {
  state: ErrorBoundaryState = { hasError: false };

  static getDerivedStateFromError(): ErrorBoundaryState {
    return { hasError: true };
  }

  render() {
    if (this.state.hasError) {
      return (
        <main
          role="alert"
          style={{
            minHeight: '100vh',
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            justifyContent: 'center',
            gap: 12,
            padding: 24,
            background: 'hsl(var(--bg-base))',
            color: 'hsl(var(--text-primary))',
            textAlign: 'center'
          }}
        >
          <h1 style={{ fontSize: 20, margin: 0 }}>Career Hub could not render this screen</h1>
          <p style={{ maxWidth: 440, color: 'hsl(var(--text-secondary))', fontSize: 14, lineHeight: 1.5 }}>
            An unexpected interface error occurred. Your saved account data has not been intentionally changed.
            Reload the application to try again.
          </p>
          <button type="button" className="btn-primary" onClick={() => window.location.reload()}>
            Reload Career Hub
          </button>
        </main>
      );
    }

    return this.props.children;
  }
}
