import { useEffect, useMemo, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../api/endpoints';
import type { DraftFile, ProposalResult, RevisionChangeType } from '../api/types';
import { useAction, useLoad } from '../components/hooks';
import { LineDiff } from '../components/LineDiff';
import { useToast } from '../components/Toast';
import { Badge, Card, Empty, Loading, when } from '../components/ui';

type PendingProposal = { result: ProposalResult; type: RevisionChangeType; instruction: string };

export function DraftPage() {
  const draftId = Number(useParams().draftId);
  const view = useLoad(() => api.draft(draftId), [draftId]);
  const { busy, run } = useAction();
  const toast = useToast();

  const [files, setFiles] = useState<DraftFile[]>([]);
  const [current, setCurrent] = useState<string | null>(null);
  const [edited, setEdited] = useState<Record<string, string>>({});
  const [instruction, setInstruction] = useState('');
  const [proposal, setProposal] = useState<PendingProposal | null>(null);
  const [compare, setCompare] = useState<{ rev: number; files: DraftFile[] } | null>(null);
  const [comment, setComment] = useState('');
  const [gapAnswers, setGapAnswers] = useState<Record<number, string>>({});

  useEffect(() => {
    if (!view.data) return;
    const live = view.data.files.filter((f) => f.action !== 'DELETE');
    setFiles(live);
    setEdited({});
    setProposal(null);
    setCompare(null);
    setCurrent((c) => (c && live.some((f) => f.path === c) ? c : live[0]?.path ?? null));
  }, [view.data]);

  const d = view.data;
  const committedOnly = useMemo(
    () => (d ? d.committedPaths.filter((p) => !d.files.some((f) => f.path === p) && !files.some((f) => f.path === p)) : []),
    [d, files],
  );
  if (!d) return <Loading error={view.error} />;

  const dr = d.draft;
  const active = dr.status === 'OPEN' || dr.status === 'IN_REVIEW' || dr.status === 'CHANGES_REQUESTED';
  const contentOf = (p: string) => edited[p] ?? files.find((f) => f.path === p)?.content ?? '';
  const answeredGaps = d.gaps.filter((g) => g.status === 'ANSWERED');

  const openCommitted = async (path: string) => {
    const c = await run(() => api.docContent(d.repo.id, path));
    if (c) { setFiles([...files, { path: c.path, action: 'UPDATE', content: c.content }]); setCurrent(c.path); }
  };
  const saveEdits = async () => {
    if (!Object.keys(edited).length) { toast('Nothing changed'); return; }
    if (await run(() => api.saveRevision(draftId, 'USER_EDIT', edited), 'Saved')) view.reload();
  };
  const deleteCurrent = async () => {
    if (!current || !confirm(`Delete ${current} in this draft?`)) return;
    if (await run(() => api.saveRevision(draftId, 'USER_EDIT', { [current]: null }))) view.reload();
  };
  const addFile = (path: string) => {
    if (!path || files.some((f) => f.path === path)) return;
    setFiles([...files, { path, action: 'CREATE', content: '' }]);
    setEdited({ ...edited, [path]: '' });
    setCurrent(path);
  };
  const propose = async (type: RevisionChangeType, text: string, call: () => Promise<ProposalResult>) => {
    toast('Asking the AI…');
    const result = await run(call);
    if (result) setProposal({ result, type, instruction: text });
  };
  const acceptProposal = async () => {
    if (!proposal) return;
    const changes: Record<string, string | null> = {};
    proposal.result.files.forEach((f) => { changes[f.path] = f.delete ? null : f.after; });
    if (await run(() => api.saveRevision(draftId, proposal.type, changes, proposal.instruction), 'Revision saved')) {
      setInstruction('');
      view.reload();
    }
  };

  return (
    <>
      <p><Link to={`/repo/${d.repo.id}/docs`}>← {d.repo.fullName}</Link></p>
      <div className="row">
        <h1 className="grow">Docs draft #{dr.id}</h1>
        <Badge value={dr.source} /> <Badge value={dr.status} /> <span className="muted">rev {dr.currentRev}</span>
      </div>
      <p className="muted">
        Commits to <code>{d.repo.docBranch}</code> / <code>{d.repo.docPath}</code> as {d.repo.approveAction === 'COMMIT' ? 'a direct commit' : 'a pull request'}.
        {dr.reviewNote && <><br />Review note: {dr.reviewNote}</>}
        {dr.commitRef && <><br />Result: {dr.commitRef}</>}
      </p>

      {active && (
        <div className="row">
          <button disabled={busy || dr.status === 'IN_REVIEW'} onClick={() => run(() => api.submitDraft(draftId), 'Submitted for admin review').then(view.reload)}>
            Submit for review
          </button>
          {d.canApprove && (
            <>
              <button disabled={busy} onClick={async () => {
                const v = await run(() => api.validateDraft(draftId));
                if (v) toast(v.errors.length ? `Errors: ${v.errors.join('; ')}` : v.warnings.length ? `OK with warnings: ${v.warnings.join('; ')}` : 'All checks passed', v.errors.length > 0);
              }}>Check</button>
              <button className="primary" disabled={busy} onClick={async () => {
                if (!confirm('Approve and write these docs to the repository?')) return;
                const r = await run(() => api.approveDraft(draftId));
                if (r) { toast(`Done: ${r.commitRef}`); view.reload(); }
              }}>Approve &amp; commit</button>
              <button disabled={busy} onClick={() => {
                const note = prompt('What should change?');
                if (note) void run(() => api.requestChanges(draftId, note)).then(view.reload);
              }}>Request changes</button>
              <button className="danger" disabled={busy} onClick={() => {
                const note = prompt('Reason for rejecting?');
                if (note !== null) void run(() => api.rejectDraft(draftId, note)).then(view.reload);
              }}>Reject</button>
            </>
          )}
        </div>
      )}

      <div className="split" style={{ marginTop: 12 }}>
        <div>
          <div className="filelist card">
            {files.map((f) => (
              <a key={f.path} href="#" className={f.path === current ? 'on' : ''} onClick={(e) => { e.preventDefault(); setCurrent(f.path); }}>
                {f.path} <Badge value={f.action} />{edited[f.path] !== undefined && ' •'}
              </a>
            ))}
            {committedOnly.length > 0 && <div className="muted" style={{ marginTop: 8 }}>Unchanged committed docs</div>}
            {committedOnly.map((p) => (
              <a key={p} href="#" onClick={(e) => { e.preventDefault(); void openCommitted(p); }}>{p}</a>
            ))}
            {d.files.filter((f) => f.action === 'DELETE').map((f) => <div key={f.path} className="muted">{f.path} (deleted)</div>)}
          </div>
          {active && <NewFile onAdd={addFile} />}
        </div>
        <div>
          {current ? (
            <>
              <div className="row">
                <b className="grow">{current}</b>
                {active && (
                  <>
                    <button className="primary" disabled={busy} onClick={saveEdits}>Save revision</button>
                    <button className="danger" disabled={busy} onClick={deleteCurrent}>Delete file</button>
                  </>
                )}
              </div>
              <textarea className="doc" readOnly={!active} value={contentOf(current)}
                onChange={(e) => setEdited({ ...edited, [current]: e.target.value })} />
              <p className="muted">
                Text between <code>&lt;!-- ai-review:locked --&gt;</code> and <code>&lt;!-- /ai-review:locked --&gt;</code> is never changed by the AI.
              </p>
            </>
          ) : <p className="muted">No files in this draft yet. Open a committed doc on the left to edit it.</p>}
        </div>
      </div>

      {active && (
        <>
          <h2>Ask the AI to change the docs</h2>
          <textarea style={{ minHeight: 70 }} value={instruction} onChange={(e) => setInstruction(e.target.value)}
            placeholder="e.g. Payment retries are 3 with exponential backoff, mention it in the payment design" />
          <div className="row">
            <button disabled={busy || !instruction.trim()}
              onClick={() => propose('AI_INSTRUCTION', instruction, () => api.propose(draftId, instruction, current ? [current] : []))}>
              Propose changes
            </button>
            <button disabled={busy || !current}
              onClick={() => current && propose('REGENERATE', `Regenerate ${current}`, () => api.regenerate(draftId, current, instruction))}>
              Regenerate this doc
            </button>
            {answeredGaps.length > 0 && (
              <button disabled={busy} onClick={() => {
                const text = 'Apply these answers from the team:\n' + answeredGaps.map((g) => `- [${g.docPath}] Q: ${g.question}\n  A: ${g.answer}`).join('\n');
                void propose('GAP_ANSWER', text, () => api.propose(draftId, text, [...new Set(answeredGaps.map((g) => g.docPath))]));
              }}>Apply answered questions</button>
            )}
          </div>
          {proposal && (
            <Card>
              <b>{proposal.result.summary || 'Proposed changes'}</b>
              {proposal.result.files.length ? (
                <>
                  {proposal.result.files.map((f) => (
                    <div key={f.path}>
                      <h3>{f.path} {f.delete && <Badge value="delete" />}</h3>
                      <LineDiff before={f.before} after={f.after} />
                    </div>
                  ))}
                  <div className="row" style={{ marginTop: 8 }}>
                    <button className="primary" disabled={busy} onClick={acceptProposal}>Accept as new revision</button>
                    <button onClick={() => setProposal(null)}>Discard</button>
                  </div>
                </>
              ) : <p className="muted">No changes proposed.</p>}
            </Card>
          )}
        </>
      )}

      <h2>Open questions</h2>
      {d.gaps.length ? d.gaps.map((g) => (
        <Card key={g.id}>
          <div className="row"><b className="grow">{g.question}</b><Badge value={g.status} /></div>
          <span className="muted">{g.docPath}</span>
          {g.answer && <p>{g.answer}</p>}
          {g.status === 'OPEN' && active && (
            <div className="row">
              <input className="grow" value={gapAnswers[g.id] ?? ''} onChange={(e) => setGapAnswers({ ...gapAnswers, [g.id]: e.target.value })} />
              <button disabled={busy || !gapAnswers[g.id]?.trim()} onClick={() => run(() => api.answerGap(g.id, gapAnswers[g.id])).then(view.reload)}>Answer</button>
            </div>
          )}
        </Card>
      )) : <Empty>None.</Empty>}

      <h2>Revisions</h2>
      <table>
        <thead><tr><th>Rev</th><th>Change</th><th>Paths</th><th>When</th><th /></tr></thead>
        <tbody>
          {d.revisions.map((rv) => (
            <tr key={rv.id}>
              <td>{rv.rev}</td>
              <td><Badge value={rv.changeType} /><br /><span className="muted">{rv.instruction}</span></td>
              <td>{rv.changedPaths.join(', ')}</td>
              <td>{when(rv.createdAt)}</td>
              <td>
                {rv.rev < dr.currentRev && (
                  <>
                    <button onClick={() => run(() => api.draftRevision(draftId, rv.rev)).then((f) => f && setCompare({ rev: rv.rev, files: f }))}>Compare</button>{' '}
                    {active && (
                      <button disabled={busy} onClick={() => {
                        if (confirm(`Roll back to revision ${rv.rev}? This creates a new revision.`)) void run(() => api.rollback(draftId, rv.rev)).then(view.reload);
                      }}>Roll back</button>
                    )}
                  </>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {compare && (
        <>
          <div className="row"><h3 className="grow">Revision {compare.rev} → {dr.currentRev}</h3><button onClick={() => setCompare(null)}>Close</button></div>
          {d.files.map((f) => (
            <div key={f.path}>
              <h3>{f.path}</h3>
              <LineDiff before={compare.files.find((x) => x.path === f.path)?.content ?? ''} after={f.content ?? ''} />
            </div>
          ))}
        </>
      )}

      <h2>Review comments</h2>
      {d.comments.length ? d.comments.map((c) => (
        <Card key={c.id}>
          <span className="muted">{c.docPath} · rev {c.rev} · {when(c.createdAt)}</span>{' '}
          {c.resolved ? <Badge value="resolved" /> : <button onClick={() => run(() => api.resolveComment(c.id)).then(view.reload)}>Resolve</button>}
          <p>{c.content}</p>
        </Card>
      )) : <Empty>No comments.</Empty>}
      <div className="row">
        <input className="grow" placeholder="Comment on the current doc" value={comment} onChange={(e) => setComment(e.target.value)} />
        <button disabled={busy || !comment.trim()} onClick={() => run(() => api.comment(draftId, current, comment)).then((c) => { if (c) { setComment(''); view.reload(); } })}>
          Comment
        </button>
      </div>
    </>
  );
}

function NewFile({ onAdd }: { onAdd: (path: string) => void }) {
  const [path, setPath] = useState('');
  return (
    <div className="row">
      <input style={{ width: 150 }} placeholder="designs/new.md" value={path} onChange={(e) => setPath(e.target.value)} />
      <button onClick={() => { onAdd(path.trim()); setPath(''); }}>Add</button>
    </div>
  );
}
