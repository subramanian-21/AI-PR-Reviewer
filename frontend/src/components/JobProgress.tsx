import { useEffect, useState } from 'react';
import { api } from '../api/endpoints';
import type { Job } from '../api/types';
import { useToast } from './Toast';

/** Polls a background job until it finishes. */
export function JobProgress({ job, label, onDone }: { job: Job; label: string; onDone?: (job: Job) => void }) {
  const [current, setCurrent] = useState<Job>(job);
  const toast = useToast();
  useEffect(() => {
    let alive = true;
    const tick = async () => {
      try {
        const j = await api.job(job.id);
        if (!alive) return;
        setCurrent(j);
        if (j.status === 'DONE') {
          toast(`${label} finished`);
          onDone?.(j);
          return;
        }
        if (j.status === 'FAILED') return;
      } catch {
        // keep polling through transient errors
      }
      if (alive) window.setTimeout(tick, 2000);
    };
    const t = window.setTimeout(tick, 1500);
    return () => {
      alive = false;
      window.clearTimeout(t);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [job.id]);
  if (current.status === 'DONE') return null;
  return (
    <div className="card">
      <div className="row">
        <b>{label}</b>
        <span className="muted">{current.status === 'FAILED' ? `Failed: ${current.error ?? ''}` : current.message ?? current.status}</span>
      </div>
      <div className="progress">
        <div style={{ width: `${current.progress ?? 0}%` }} />
      </div>
    </div>
  );
}
