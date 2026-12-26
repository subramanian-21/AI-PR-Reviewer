import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../api/endpoints';
import type { AuditLog, TeamRole } from '../api/types';
import { useAuth } from '../components/Auth';
import { useAction, useLoad } from '../components/hooks';
import { Badge, Card, Empty, Loading, when } from '../components/ui';

export function TeamPage() {
  const teamId = Number(useParams().teamId);
  const { me } = useAuth();
  const team = useLoad(() => api.team(teamId), [teamId]);
  const workspaces = useLoad(() => api.workspaces(teamId), [teamId]);
  const { busy, run } = useAction();
  const [wsName, setWsName] = useState('');
  const [inviteLogin, setInviteLogin] = useState('');
  const [inviteRole, setInviteRole] = useState<TeamRole>('MEMBER');
  const [inviteLink, setInviteLink] = useState<string | null>(null);
  const [audit, setAudit] = useState<AuditLog[] | null>(null);

  if (!team.data || !workspaces.data) return <Loading error={team.error ?? workspaces.error} />;
  const t = team.data;
  const admin = t.myRole === 'ADMIN';
  const reloadAll = () => { team.reload(); workspaces.reload(); };

  return (
    <>
      <div className="row">
        <h1 className="grow">{t.team.name}</h1>
        <Badge value={t.myRole} />
        {admin && (
          <button onClick={() => {
            const name = prompt('Team name', t.team.name);
            if (name) void run(() => api.renameTeam(teamId, name)).then(team.reload);
          }}>Rename</button>
        )}
      </div>

      <h2>Workspaces</h2>
      {workspaces.data.length ? workspaces.data.map((w) => (
        <Card key={w.workspace.id} className="row">
          <Link className="grow" to={`/ws/${w.workspace.id}`}><b>{w.workspace.name}</b></Link>
          <span className="muted">{w.repoCount} repos</span>
          <Badge value={w.myRole} />
        </Card>
      )) : <Empty>No workspaces yet.</Empty>}
      {admin && (
        <div className="row">
          <input placeholder="New workspace name" value={wsName} onChange={(e) => setWsName(e.target.value)} />
          <button className="primary" disabled={busy || !wsName.trim()}
            onClick={() => run(() => api.createWorkspace(teamId, wsName), 'Workspace created').then((ws) => { if (ws) { setWsName(''); workspaces.reload(); } })}>
            Create workspace
          </button>
        </div>
      )}

      <h2>Members</h2>
      <table>
        <thead><tr><th>Name</th><th>Login</th><th>Role</th><th /></tr></thead>
        <tbody>
          {t.members.map((m) => (
            <tr key={m.userId}>
              <td>{m.name}</td>
              <td>{m.logins.join(', ')}</td>
              <td><Badge value={m.role} /></td>
              <td>
                {admin && m.userId !== me?.user.id && (
                  <>
                    <button onClick={() => run(() => api.changeTeamRole(teamId, m.userId, m.role === 'ADMIN' ? 'MEMBER' : 'ADMIN')).then(team.reload)}>
                      Make {m.role === 'ADMIN' ? 'member' : 'admin'}
                    </button>{' '}
                    <button className="danger" onClick={() => {
                      if (confirm('Remove this member from the team and all its workspaces?')) void run(() => api.removeTeamMember(teamId, m.userId)).then(reloadAll);
                    }}>Remove</button>
                  </>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>

      {admin && (
        <>
          <h3>Invite</h3>
          <div className="row">
            <input placeholder="GitHub login" value={inviteLogin} onChange={(e) => setInviteLogin(e.target.value)} />
            <select value={inviteRole} onChange={(e) => setInviteRole(e.target.value as TeamRole)}><option>MEMBER</option><option>ADMIN</option></select>
            <button disabled={busy || !inviteLogin.trim()} onClick={async () => {
              const r = await run(() => api.invite(teamId, inviteLogin.trim(), inviteRole), 'Invited');
              if (r) {
                const token = r.acceptPath.split('/')[3];
                setInviteLink(`${window.location.origin}/#/invite/${token}`);
                setInviteLogin('');
                team.reload();
              }
            }}>Invite</button>
          </div>
          {inviteLink && <p className="muted">They join automatically when they sign in, or share this link: <code>{inviteLink}</code></p>}
          {t.invites.length > 0 && (
            <table>
              <thead><tr><th>Login</th><th>Role</th><th>Status</th><th>Expires</th><th /></tr></thead>
              <tbody>
                {t.invites.map((i) => (
                  <tr key={i.id}>
                    <td>{i.login}</td><td>{i.role}</td><td><Badge value={i.status} /></td><td>{when(i.expiresAt)}</td>
                    <td>{i.status === 'PENDING' && <button onClick={() => run(() => api.revokeInvite(teamId, i.id)).then(team.reload)}>Revoke</button>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}

          <h2>Audit log</h2>
          {audit === null ? (
            <button onClick={() => run(() => api.audit(teamId)).then((a) => a && setAudit(a))}>Show audit log</button>
          ) : (
            <table>
              <thead><tr><th>When</th><th>Action</th><th>Target</th><th>Details</th></tr></thead>
              <tbody>
                {audit.map((l) => (
                  <tr key={l.id}>
                    <td>{when(l.createdAt)}</td><td>{l.action}</td><td>{l.targetType} {l.targetId}</td>
                    <td><code>{JSON.stringify(l.details)}</code></td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </>
      )}
    </>
  );
}
