import type { ReactNode } from 'react';

export function Loading({ label = 'Loading…', height = 220 }: { label?: string; height?: number }) {
  return <div className="state skeleton" style={{ height }} role="status" aria-live="polite"><span>{label}</span></div>;
}

export function ErrorBox({ message, onRetry }: { message: string; onRetry?: () => void }) {
  return (
    <div className="state state-error" role="alert">
      <strong>Could not load this data</strong>
      <span>{message}</span>
      {onRetry && <button className="btn" onClick={onRetry}>Try again</button>}
    </div>
  );
}

export function Empty({ title, children, height = 220 }: { title: string; children?: ReactNode; height?: number }) {
  return <div className="state state-empty" style={{ minHeight: height }}><strong>{title}</strong>{children && <span>{children}</span>}</div>;
}

/** Plain-language definition shown under a chart or table. */
export function Explain({ children }: { children: ReactNode }) {
  return (
    <details className="explain">
      <summary>How this is calculated</summary>
      <div>{children}</div>
    </details>
  );
}

export function Panel({ title, sub, actions, children, className = '' }:
  { title: string; sub?: string; actions?: ReactNode; children: ReactNode; className?: string }) {
  return (
    <section className={`panel ${className}`}>
      <header className="panel-head">
        <div><h2>{title}</h2>{sub && <p className="sub">{sub}</p>}</div>
        {actions && <div className="panel-actions no-print">{actions}</div>}
      </header>
      {children}
    </section>
  );
}
