import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api } from '../api/endpoints';
import type { Job, ScmRepo, TeamMemberView } from '../api/types';
import { useAction, useLoad } from '../components/hooks';
import { JobProgress } from '../components/JobProgress';
import { Badge, Card, Empty, Loading, short, when } from '../components/ui';

export function WorkspacePage() {
  const wsId = Number(useParams().wsId);
  const navigate = useNavigate();
  const ws = useLoad(() => api.workspace(wsId), [wsId]);
  const syncs = useLoad(() => api.syncHistory(wsId), [wsId]);
  const { busy, run } = useAction();
  const [picked, setPicked] = useState<Set<number>>(new Set());
  const [syncJob, setSyncJob] = useState<Job | null>(null);
  const [available, setAvailable] = useState<ScmRepo[] | null>(null);
  const [repoChoice, setRepoChoice] = useState('');
  const [teamMembers, setTeamMembers] = useState<TeamMemberView[] | null>(null);
  const [memberChoice, setMemberChoice] = useState('');

  if (!ws.data || !syncs.data) return <Loading error={ws.error ?? syncs.error} />;
  const w = ws.data;
  const admin = w.myRole === 'ADMIN';
  const repoName = (id: number) => w.repos.find((r) => r.id === id)?.fullName ?? String(id);
  const toggle = (id: number) => {
    const next = new Set(picked);
    if (next.has(id)) next.delete(id); else next.add(id);
    setPicked(next);
  };
  const memberIds = new Set(w.members.map((m) => m.userId));

  return (
    <>
      <p><Link to={`/team/${w.workspace.teamId}`}>← Team</Link></p>
      <div className="row">
        <h1 className="grow">{w.workspace.name}</h1>
        <Badge value={w.myRole} />
        {admin && (
          <button className="danger" onClick={() => {
            if (confirm('Delete this workspace and remove its repos from the app? Docs stay in the repos.')) {
              void run(() => api.deleteWorkspace(wsId)).then(() => navigate(`/team/${w.workspace.teamId}`));
            }
          }}>Delete</button>
        )}
      </div>
      <p className="muted">{w.workspace.description}</p>
      {syncJob && <JobProgress job={syncJob} label="Docs sync" onDone={() => { setSyncJob(null); ws.reload(); syncs.reload(); }} />}

      <h2>Repositories</h2>
      <table>
        <thead><tr><th /><th>Repo</th><th>Docs</th><th>Doc synced at</th><th>Head</th></tr></thead>
        <tbody>
          {w.repos.length ? w.repos.map((r) => (
            <tr key={r.id}>
              <td><input type="checkbox" checked={picked.has(r.id)} onChange={() => toggle(r.id)} /></td>
              <td><Link to={`/repo/${r.id}`}>{r.fullName}</Link></td>
              <td><Badge value={r.docStatus} /></td>
              <td>{short(r.docSyncedSha)}</td>
              <td>{short(r.headSha)}</td>
            </tr>
          )) : <tr><td colSpan={5} className="muted">No repos yet.</td></tr>}
        </tbody>
      </table>
      <div className="row" style={{ marginTop: 8 }}>
        <button className="primary" disabled={busy || !!syncJob || !w.repos.length}
          onClick={() => run(() => api.startSync(wsId, [...picked])).then((r) => r && setSyncJob(r.job))}>
          {picked.size ? `Sync docs of ${picked.size} repo(s)` : 'Sync docs of all repos'}
        </button>
      </div>

      {admin && (
        <>
          <h3>Add repository</h3>
          <div className="row">
            {available === null ? (
              <button disabled={busy} onClick={() => run(() => api.availableRepos(wsId)).then((r) => r && setAvailable(r))}>Load your repositories</button>
            ) : (
              <>
                <select value={repoChoice} onChange={(e) => setRepoChoice(e.target.value)}>
                  <option value="">Choose a repository…</option>
                  {available.filter((r) => !w.repos.some((x) => x.fullName === r.fullName)).map((r) => (
                    <option key={r.externalId} value={r.fullName}>{r.fullName}</option>
                  ))}
                </select>
                <button className="primary" disabled={busy || !repoChoice}
                  onClick={() => run(() => api.addRepo(wsId, repoChoice), 'Repo added').then((r) => { if (r) { setRepoChoice(''); ws.reload(); } })}>
                  Add
                </button>
              </>
            )}
          </div>
        </>
      )}

      {w.drafts.length > 0 && (
        <>
          <h2>Open doc drafts</h2>
          {w.drafts.map((d) => (
            <Card key={d.id} className="row">
              <Link className="grow" to={`/draft/${d.id}`}>Draft #{d.id} · {repoName(d.repoId)} (rev {d.currentRev})</Link>
              <Badge value={d.source} /> <Badge value={d.status} />
            </Card>
          ))}
        </>
      )}

      <h2>Recent syncs</h2>
      {syncs.data.length ? syncs.data.map((s) => (
        <Card key={s.run.id}>
          <div className="row">
            <b className="grow">Sync #{s.run.id}</b>
            <Badge value={s.run.scope} /> <Badge value={s.run.status} />
            <span className="muted">{when(s.run.createdAt)}</span>
          </div>
          {s.repos.map((r) => (
            <div key={r.id} className="row">
              <span className="grow">{repoName(r.repoId)}</span>
              <Badge value={r.result} />
              <span className="muted">{short(r.fromSha)} → {short(r.toSha)}</span>
              {r.error && <span className="muted">{r.error}</span>}
            </div>
          ))}
        </Card>
      )) : <Empty>No syncs yet.</Empty>}

      <h2>Members</h2>
      <table>
        <thead><tr><th>Name</th><th>Role</th><th /></tr></thead>
        <tbody>
          {w.members.map((m) => (
            <tr key={m.userId}>
              <td>{m.name}</td>
              <td><Badge value={m.role} /> {m.viaTeamAdmin && <span className="muted">(team admin)</span>}</td>
              <td>
                {admin && !m.viaTeamAdmin && (
                  <>
                    <button onClick={() => run(() => api.addWorkspaceMember(wsId, m.userId, m.role === 'ADMIN' ? 'MEMBER' : 'ADMIN')).then(ws.reload)}>
                      Make {m.role === 'ADMIN' ? 'member' : 'admin'}
                    </button>{' '}
                    <button className="danger" onClick={() => run(() => api.removeWorkspaceMember(wsId, m.userId)).then(ws.reload)}>Remove</button>
                  </>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {admin && (
        <div className="row" style={{ marginTop: 8 }}>
          {teamMembers === null ? (
            <button onClick={() => run(() => api.team(w.workspace.teamId)).then((t) => t && setTeamMembers(t.members))}>Add a team member</button>
          ) : (
            <>
              <select value={memberChoice} onChange={(e) => setMemberChoice(e.target.value)}>
                <option value="">Choose a team member…</option>
                {teamMembers.filter((m) => !memberIds.has(m.userId)).map((m) => (
                  <option key={m.userId} value={m.userId}>{m.name ?? m.logins[0]}</option>
                ))}
              </select>
              <button disabled={!memberChoice} onClick={() => run(() => api.addWorkspaceMember(wsId, Number(memberChoice), 'MEMBER'))
                .then(() => { setMemberChoice(''); ws.reload(); })}>Add</button>
            </>
          )}
        </div>
      )}
    </>
  );
}
