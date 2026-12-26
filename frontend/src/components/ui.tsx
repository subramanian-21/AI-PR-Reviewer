import type { ReactNode } from 'react';

export const short = (sha?: string | null) => (sha ? sha.slice(0, 7) : '—');
export const when = (t?: string | null) => (t ? new Date(t).toLocaleString() : '');

export function Badge({ value }: { value?: string | null }) {
  if (!value) return null;
  return <span className={`badge ${value}`}>{value.replace(/_/g, ' ').toLowerCase()}</span>;
}

export function Loading({ error }: { error?: string | null }) {
  return error ? <div className="card">{error}</div> : <p className="muted">Loading…</p>;
}

export function Card({ children, className = '' }: { children: ReactNode; className?: string }) {
  return <div className={`card ${className}`}>{children}</div>;
}

export function Empty({ children }: { children: ReactNode }) {
  return <p className="muted">{children}</p>;
}
