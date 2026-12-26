import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { api } from '../../api/endpoints';
import type { Job } from '../../api/types';
import { useAction, useLoad } from '../../components/hooks';
import { JobProgress } from '../../components/JobProgress';
import { Loading } from '../../components/ui';
import type { TabProps } from './types';

export function DocsTab({ detail, reload }: TabProps) {
  const repo = detail.repo;
  const navigate = useNavigate();
  const docs = useLoad(() => api.docs(repo.id), [repo.id]);
  const { busy, run } = useAction();
  const [job, setJob] = useState<Job | null>(null);
  const [selected, setSelected] = useState<{ path: string; content: string } | null>(null);
  if (!docs.data) return <Loading error={docs.error} />;

  return (
    <>
      <div className="row" style={{ margin: '12px 0' }}>
        <button disabled={busy} onClick={() => run(() => api.refreshDocs(repo.id), 'Docs index refreshed').then(() => { docs.reload(); reload(); })}>
          Refresh from repo
        </button>
        {!detail.activeDraft && !job && (
          <>
            <button className="primary" disabled={busy} onClick={() => run(() => api.generateDocs(repo.id)).then((j) => j && setJob(j))}>
              {docs.data.length ? 'Regenerate all docs' : 'Generate design docs'}
            </button>
            <button disabled={busy} onClick={() => run(() => api.startDraft(repo.id)).then((d) => d && navigate(`/draft/${d.id}`))}>
              Edit docs (new draft)
            </button>
          </>
        )}
      </div>
      {job && <JobProgress job={job} label="Generating design docs" onDone={() => { setJob(null); reload(); }} />}
      <div className="split">
        <div className="filelist card">
          {docs.data.length ? docs.data.map((d) => (
            <a key={d.path} href="#" className={selected?.path === d.path ? 'on' : ''}
              onClick={(e) => { e.preventDefault(); void run(() => api.docContent(repo.id, d.path)).then((c) => c && setSelected(c)); }}>
              {d.path}<br /><span className="muted">{d.docType}</span>
            </a>
          )) : <span className="muted">No committed docs.</span>}
        </div>
        <div>
          {selected ? <><h3>{selected.path}</h3><pre>{selected.content}</pre></> : <p className="muted">Select a doc.</p>}
        </div>
      </div>
    </>
  );
}
