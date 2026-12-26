import { useState } from 'react';
import { apiUrl } from '../api/client';
import { api } from '../api/endpoints';
import type { Platform, PlatformRequest } from '../api/types';
import { useAction, useLoad } from '../components/hooks';
import { Badge, Card, Loading } from '../components/ui';

const blank: PlatformRequest = {
  type: 'GITHUB', name: 'GitHub', webUrl: 'https://github.com', apiUrl: 'https://api.github.com',
  oauthClientId: '', oauthClientSecret: null, oauthScopes: 'read:user,user:email,repo', loginEnabled: true, enabled: true,
};

function toRequest(p: Platform): PlatformRequest {
  return { ...p, oauthClientSecret: null };
}

export function AdminPage() {
  const { data, error, reload } = useLoad(() => api.platforms(), []);
  const [editing, setEditing] = useState<number | null>(null);
  const [form, setForm] = useState<PlatformRequest>(blank);
  const { busy, run } = useAction();
  if (!data) return <Loading error={error} />;

  const set = <K extends keyof PlatformRequest>(k: K, v: PlatformRequest[K]) => setForm({ ...form, [k]: v });
  const save = async () => {
    const req = { ...form, oauthClientSecret: form.oauthClientSecret || null };
    const ok = await run(() => (editing ? api.updatePlatform(editing, req) : api.createPlatform(req)), 'Saved');
    if (ok) { setEditing(null); setForm(blank); reload(); }
  };

  return (
    <>
      <h1>Platforms</h1>
      <p className="muted">OAuth callback URL for platform N: <code>{apiUrl('/login/oauth2/code/N')}</code></p>
      <table>
        <thead><tr><th>Id</th><th>Name</th><th>Type</th><th>API</th><th>Status</th><th /></tr></thead>
        <tbody>
          {data.map((p) => (
            <tr key={p.id}>
              <td>{p.id}</td><td>{p.name}</td><td>{p.type}</td><td>{p.apiUrl}</td>
              <td><Badge value={p.enabled ? 'enabled' : 'disabled'} /> {!p.loginEnabled && <Badge value="no sign-in" />}</td>
              <td><button onClick={() => { setEditing(p.id); setForm(toRequest(p)); }}>Edit</button></td>
            </tr>
          ))}
        </tbody>
      </table>
      <Card>
        <h3>{editing ? `Edit platform ${editing}` : 'Add platform'}</h3>
        <div className="row">
          <select value={form.type} onChange={(e) => set('type', e.target.value as PlatformRequest['type'])}><option>GITHUB</option></select>
          <input placeholder="Name" value={form.name} onChange={(e) => set('name', e.target.value)} />
        </div>
        <p className="row">
          <input size={40} placeholder="Web URL" value={form.webUrl} onChange={(e) => set('webUrl', e.target.value)} />
          <input size={40} placeholder="API URL" value={form.apiUrl} onChange={(e) => set('apiUrl', e.target.value)} />
        </p>
        <p className="row">
          <input size={40} placeholder="OAuth client id" value={form.oauthClientId} onChange={(e) => set('oauthClientId', e.target.value)} />
          <input size={40} type="password" placeholder={editing ? 'Client secret (empty = keep)' : 'Client secret'}
            value={form.oauthClientSecret ?? ''} onChange={(e) => set('oauthClientSecret', e.target.value)} />
        </p>
        <p className="row">
          <input size={40} placeholder="Scopes" value={form.oauthScopes} onChange={(e) => set('oauthScopes', e.target.value)} />
          <label><input type="checkbox" checked={form.loginEnabled} onChange={(e) => set('loginEnabled', e.target.checked)} /> Sign-in enabled</label>
          <label><input type="checkbox" checked={form.enabled} onChange={(e) => set('enabled', e.target.checked)} /> Enabled</label>
        </p>
        <div className="row">
          <button className="primary" disabled={busy} onClick={save}>Save</button>
          {editing && <button onClick={() => { setEditing(null); setForm(blank); }}>Cancel</button>}
        </div>
      </Card>
    </>
  );
}
