import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../api/endpoints';
import { useAction, useLoad } from '../components/hooks';
import { Markdown } from '../components/Markdown';
import { Badge, Card, Empty, Loading, short } from '../components/ui';

export function ReviewPage() {
  const reviewId = Number(useParams().reviewId);
  const detail = useLoad(() => api.review(reviewId), [reviewId]);
  const { busy, run } = useAction();
  const [picked, setPicked] = useState<Set<number>>(new Set());
  const [withSummary, setWithSummary] = useState(true);

  useEffect(() => {
    if (detail.data) setPicked(new Set(detail.data.findings.filter((f) => !f.posted).map((f) => f.id)));
  }, [detail.data]);

  if (!detail.data) return <Loading error={detail.error} />;
  const { review: rv, repo, findings } = detail.data;
  const toggle = (id: number) => {
    const next = new Set(picked);
    if (next.has(id)) next.delete(id); else next.add(id);
    setPicked(next);
  };
  const publish = async () => {
    if (!confirm(`Post ${picked.size} finding(s) to PR #${rv.prNumber} under your account?`)) return;
    const r = await run(() => api.publish(reviewId, [...picked], withSummary));
    if (r) detail.reload();
  };

  return (
    <>
      <p><Link to={`/repo/${repo.id}`}>← {repo.fullName}</Link></p>
      <div className="row">
        <h1 className="grow">PR #{rv.prNumber}: {rv.prTitle}</h1>
        <Badge value={rv.mode} /> <Badge value={rv.status} /> <Badge value={rv.riskLevel} />
      </div>
      <p className="muted">
        {rv.model && `${rv.model} · `}{rv.tokensUsed ?? 0} tokens · {Math.round((rv.durationMs ?? 0) / 1000)}s · head {short(rv.headSha)}
        {rv.docsUsed && rv.docsUsed.length > 0 && (
          <><br />Docs used: {rv.docsUsed.map((x) => x.path + (x.fromDraft ? ' (draft)' : '')).join(', ')}</>
        )}
      </p>
      {rv.error && <Card>Failed: {rv.error}</Card>}
      {rv.summary && <Card><Markdown text={rv.summary} /></Card>}

      <h2>Findings ({findings.length})</h2>
      {findings.length ? findings.map((f) => (
        <Card key={f.id} className={`finding ${f.severity}`}>
          <div className="row">
            {!f.posted && <input type="checkbox" checked={picked.has(f.id)} onChange={() => toggle(f.id)} />}
            <b className="grow">{f.filePath}:{f.startLine}</b>
            <Badge value={f.severity} /> <Badge value={f.category} />
            <span className="muted">conf {(f.confidence ?? 0).toFixed(2)}</span>
            {!f.inDiff && <Badge value="outside diff" />}
            {f.posted && <Badge value="posted" />}
          </div>
          <p>{f.message}</p>
          {f.suggestion && <p className="muted">Suggestion: {f.suggestion}</p>}
          {(f.evidence ?? []).map((e, i) => (
            <pre key={i}>{e.file}{e.line ? `:${e.line}` : ''}  {e.verified ? '✓' : ''}{'\n'}{e.snippet}</pre>
          ))}
          <div className="row">
            <button disabled={busy || f.feedback === 'UP'} onClick={() => run(() => api.feedback(f.id, 'UP')).then(detail.reload)}>👍 Useful</button>
            <button disabled={busy || f.feedback === 'DOWN'} onClick={() => run(() => api.feedback(f.id, 'DOWN')).then(detail.reload)}>👎 Wrong</button>
          </div>
        </Card>
      )) : <Empty>No findings.</Empty>}

      {rv.status === 'DONE' && (
        <div className="row">
          <label><input type="checkbox" checked={withSummary} onChange={(e) => setWithSummary(e.target.checked)} /> Include summary</label>
          <button className="primary" disabled={busy || (!picked.size && !withSummary)} onClick={publish}>Post selected to the PR</button>
        </div>
      )}
    </>
  );
}
