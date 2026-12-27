import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../../api/endpoints';
import type { Job, Review, ReviewMode } from '../../api/types';
import { useAction, useLoad } from '../../components/hooks';
import { JobProgress } from '../../components/JobProgress';
import { Badge, Card, Empty, Loading, when } from '../../components/ui';
import type { TabProps } from './types';

export function PullsTab({ detail }: TabProps) {
  const repo = detail.repo;
  const navigate = useNavigate();
  const pulls = useLoad(() => api.pulls(repo.id), [repo.id]);
  const { busy, run } = useAction();
  const [running, setRunning] = useState<{ job: Job; reviewId: number; pr: number } | null>(null);
  const [history, setHistory] = useState<{ pr: number; reviews: Review[] } | null>(null);
  if (!pulls.data) return <Loading error={pulls.error} />;

  const hasDocs = repo.docStatus === 'READY' || repo.docStatus === 'DOC_OUTDATED';
  const outdated = repo.docStatus === 'DOC_OUTDATED';
  const start = async (pr: number, mode: ReviewMode, syncFirst = false) => {
    const r = await run(() => api.requestReview(repo.id, pr, mode, syncFirst));
    if (r) setRunning({ job: r.job, reviewId: r.review.id, pr });
  };

  return (
    <>
      {!hasDocs && (
        <Card>No base design docs yet: only <b>Quick</b> (language-level) reviews are available. Generate docs on the Design docs tab for design-aware reviews.</Card>
      )}
      {outdated && <Card>Docs are older than the latest commit. A full review still works (with a warning), or choose <b>Sync &amp; review</b>.</Card>}
      {running && (
        <JobProgress job={running.job} label={`Review of PR #${running.pr}`} onDone={() => navigate(`/review/${running.reviewId}`)} />
      )}
      <table>
        <thead><tr><th>#</th><th>Title</th><th>Author</th><th>Branch</th><th /></tr></thead>
        <tbody>
          {pulls.data.length ? pulls.data.map((p) => (
            <tr key={p.number}>
              <td><a href={p.url} target="_blank" rel="noreferrer">#{p.number}</a></td>
              <td>{p.title} {p.draft && <Badge value="draft" />}</td>
              <td>{p.author}</td>
              <td><code>{p.headRef}</code> → <code>{p.baseRef}</code></td>
              <td><div className="row">
                <button disabled={busy || !!running} onClick={() => start(p.number, 'QUICK')}>Quick</button>
                {hasDocs && <button className="primary" disabled={busy || !!running} onClick={() => start(p.number, 'FULL')}>Full review</button>}
                {outdated && <button disabled={busy || !!running} onClick={() => start(p.number, 'FULL', true)}>Sync &amp; review</button>}
                <button onClick={() => run(() => api.pullReviews(repo.id, p.number)).then((r) => r && setHistory({ pr: p.number, reviews: r }))}>History</button>
              </div></td>
            </tr>
          )) : <tr><td colSpan={5} className="muted">No open pull requests.</td></tr>}
        </tbody>
      </table>
      {history && (
        <>
          <h3>Reviews of PR #{history.pr}</h3>
          {history.reviews.length ? history.reviews.map((rv) => (
            <Card key={rv.id} className="row">
              <Link className="grow" to={`/review/${rv.id}`}>Review #{rv.id}</Link>
              <Badge value={rv.mode} /> <Badge value={rv.status} /> <Badge value={rv.riskLevel} />
              <span className="muted">{when(rv.createdAt)}</span>
            </Card>
          )) : <Empty>None yet.</Empty>}
        </>
      )}
    </>
  );
}
