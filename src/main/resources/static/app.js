/* AI PR Reviewer dashboard: vanilla JS, hash routing, JSON API. */
'use strict';

const $app = document.getElementById('app');
const $nav = document.getElementById('nav');
let ME = null;

// ------------------------------------------------------------------ helpers
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const badge = (v) => v ? `<span class="badge ${esc(v)}">${esc(String(v).replace(/_/g, ' ').toLowerCase())}</span>` : '';
const when = (t) => t ? new Date(t).toLocaleString() : '';
const short = (sha) => sha ? String(sha).slice(0, 7) : '—';

function csrf() {
  const m = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]+)/);
  return m ? decodeURIComponent(m[1]) : '';
}

async function api(method, url, body) {
  const res = await fetch(url, {
    method,
    headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': csrf() },
    credentials: 'same-origin',
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (res.status === 401) { ME = null; location.hash = '#/'; throw new Error('Please sign in'); }
  const text = await res.text();
  const data = text ? JSON.parse(text) : null;
  if (!res.ok) throw new Error((data && (data.message || data.error)) || res.statusText);
  return data;
}
const GET = (u) => api('GET', u);
const POST = (u, b) => api('POST', u, b ?? {});
const PUT = (u, b) => api('PUT', u, b ?? {});
const DEL = (u) => api('DELETE', u);

function toast(msg, err) {
  const t = document.getElementById('toast');
  t.textContent = msg; t.className = err ? 'err' : ''; t.hidden = false;
  clearTimeout(toast.timer); toast.timer = setTimeout(() => { t.hidden = true; }, 5000);
}

/** Wraps an async click handler with error reporting. */
const act = (fn) => async (e) => {
  const btn = e && e.currentTarget; if (btn) btn.disabled = true;
  try { await fn(e); } catch (err) { toast(err.message, true); } finally { if (btn) btn.disabled = false; }
};

function on(id, fn) { const el = document.getElementById(id); if (el) el.onclick = act(fn); }

async function waitJob(job, label, onDone) {
  const box = document.createElement('div');
  box.className = 'card';
  box.innerHTML = `<div class="row"><b>${esc(label)}</b><span class="muted" id="jobmsg"></span></div><div class="progress"><div style="width:0"></div></div>`;
  $app.prepend(box);
  for (;;) {
    await new Promise((r) => setTimeout(r, 2000));
    const j = await GET(`/api/jobs/${job.id}`);
    box.querySelector('.progress div').style.width = (j.progress || 0) + '%';
    box.querySelector('#jobmsg').textContent = j.message || j.status;
    if (j.status === 'DONE') { box.remove(); toast(label + ' finished'); if (onDone) onDone(j); return; }
    if (j.status === 'FAILED') { box.querySelector('#jobmsg').textContent = 'Failed: ' + (j.error || ''); return; }
  }
}

function lineDiff(a, b) {
  const A = (a || '').split('\n'); const B = (b || '').split('\n');
  const n = A.length; const m = B.length;
  if (n * m > 4_000_000) return `<div class="del">${esc(a)}</div><div class="add">${esc(b)}</div>`;
  const dp = Array.from({ length: n + 1 }, () => new Uint32Array(m + 1));
  for (let i = n - 1; i >= 0; i--) for (let j = m - 1; j >= 0; j--) dp[i][j] = A[i] === B[j] ? dp[i + 1][j + 1] + 1 : Math.max(dp[i + 1][j], dp[i][j + 1]);
  const out = []; let i = 0; let j = 0;
  while (i < n && j < m) {
    if (A[i] === B[j]) { out.push(`<div>  ${esc(A[i])}</div>`); i++; j++; }
    else if (dp[i + 1][j] >= dp[i][j + 1]) out.push(`<div class="del">- ${esc(A[i++])}</div>`);
    else out.push(`<div class="add">+ ${esc(B[j++])}</div>`);
  }
  while (i < n) out.push(`<div class="del">- ${esc(A[i++])}</div>`);
  while (j < m) out.push(`<div class="add">+ ${esc(B[j++])}</div>`);
  return out.join('');
}

// ------------------------------------------------------------------ router
const routes = [
  [/^#\/?$/, home],
  [/^#\/team\/(\d+)$/, team],
  [/^#\/ws\/(\d+)$/, workspace],
  [/^#\/repo\/(\d+)(?:\/(\w+))?$/, repo],
  [/^#\/draft\/(\d+)$/, draft],
  [/^#\/review\/(\d+)$/, review],
  [/^#\/admin$/, admin],
  [/^#\/notifications$/, notifications],
];

async function render() {
  if (!ME) {
    try { ME = await GET('/api/me'); } catch (e) { ME = null; }
  }
  renderNav();
  if (!ME) { await landing(); return; }
  const hash = location.hash || '#/';
  for (const [re, view] of routes) {
    const m = hash.match(re);
    if (m) {
      $app.innerHTML = '<p class="muted">Loading…</p>';
      try { await view(...m.slice(1)); } catch (e) { $app.innerHTML = `<div class="card">${esc(e.message)}</div>`; }
      return;
    }
  }
  $app.innerHTML = '<p>Not found</p>';
}
window.addEventListener('hashchange', render);
window.addEventListener('load', render);

function renderNav() {
  if (!ME) { $nav.innerHTML = ''; return; }
  $nav.innerHTML = `
    ${ME.systemAdmin ? '<a href="#/admin">Admin</a>' : ''}
    <a href="#/notifications">Notifications</a>
    <span class="muted">${esc(ME.login)}</span>
    <form method="post" action="/logout" style="margin:0"><input type="hidden" name="_csrf" value="${esc(csrf())}"><button>Sign out</button></form>`;
}

async function landing() {
  const platforms = await GET('/api/public/platforms').catch(() => []);
  $app.innerHTML = `<div class="landing">
    <h1>AI PR Reviewer</h1>
    <p class="muted">Pull request reviews that understand your design docs.</p>
    ${platforms.length ? platforms.map((p) => `<a class="btn" href="/oauth2/authorization/${p.id}">Sign in with ${esc(p.name)}</a>`).join('')
      : '<p>No sign-in platform is configured yet. Set BOOTSTRAP_GITHUB_CLIENT_ID / SECRET and restart.</p>'}
  </div>`;
}

// ------------------------------------------------------------------ home / team
async function home() {
  const teams = ME.teams || [];
  if (teams.length === 1) { location.hash = `#/team/${teams[0].id}`; return; }
  $app.innerHTML = `<h1>Your teams</h1>${teams.map((t) => `<div class="card"><a href="#/team/${t.id}"><b>${esc(t.name)}</b></a> ${badge(t.role)}</div>`).join('') || '<p class="muted">No team yet.</p>'}`;
}

async function team(teamId) {
  const [t, wss] = await Promise.all([GET(`/api/teams/${teamId}`), GET(`/api/teams/${teamId}/workspaces`)]);
  const admin = t.myRole === 'ADMIN';
  $app.innerHTML = `
    <div class="row"><h1 class="grow">${esc(t.team.name)}</h1>${badge(t.myRole)}
      ${admin ? '<button id="rename">Rename</button>' : ''}</div>
    <h2>Workspaces</h2>
    ${wss.map((w) => `<div class="card row"><a class="grow" href="#/ws/${w.workspace.id}"><b>${esc(w.workspace.name)}</b></a>
      <span class="muted">${w.repoCount} repos</span>${badge(w.myRole)}</div>`).join('') || '<p class="muted">No workspaces yet.</p>'}
    ${admin ? `<div class="row"><input id="wsname" placeholder="New workspace name"><button class="primary" id="addws">Create workspace</button></div>` : ''}
    <h2>Members</h2>
    <table><tr><th>Name</th><th>Login</th><th>Role</th><th></th></tr>
    ${t.members.map((m) => `<tr><td>${esc(m.name)}</td><td>${esc((m.logins || []).join(', '))}</td><td>${badge(m.role)}</td>
      <td>${admin && m.userId !== ME.user.id ? `<button data-role="${m.userId}" data-to="${m.role === 'ADMIN' ? 'MEMBER' : 'ADMIN'}">Make ${m.role === 'ADMIN' ? 'member' : 'admin'}</button>
      <button class="danger" data-remove="${m.userId}">Remove</button>` : ''}</td></tr>`).join('')}</table>
    ${admin ? `<h3>Invite</h3><div class="row"><input id="invlogin" placeholder="GitHub login"><select id="invrole"><option>MEMBER</option><option>ADMIN</option></select>
      <button id="invite">Invite</button></div>
      ${t.invites.length ? `<table><tr><th>Login</th><th>Role</th><th>Status</th><th>Expires</th><th></th></tr>${t.invites.map((i) => `<tr><td>${esc(i.login)}</td><td>${esc(i.role)}</td><td>${badge(i.status)}</td><td>${when(i.expiresAt)}</td>
        <td>${i.status === 'PENDING' ? `<button data-revoke="${i.id}">Revoke</button>` : ''}</td></tr>`).join('')}</table>` : ''}
      <h2>Audit log</h2><div id="audit"><button id="loadaudit">Show audit log</button></div>` : ''}`;
  on('rename', async () => { const name = prompt('Team name', t.team.name); if (name) { await PUT(`/api/teams/${teamId}`, { name }); render(); } });
  on('addws', async () => { await POST(`/api/teams/${teamId}/workspaces`, { name: document.getElementById('wsname').value }); render(); });
  on('invite', async () => {
    const r = await POST(`/api/teams/${teamId}/invites`, { login: document.getElementById('invlogin').value, role: document.getElementById('invrole').value });
    toast(`Invited. They join automatically when they sign in. Link: ${location.origin}/#/invite (token in ${r.acceptPath})`); render();
  });
  on('loadaudit', async () => {
    const logs = await GET(`/api/teams/${teamId}/audit`);
    document.getElementById('audit').innerHTML = `<table><tr><th>When</th><th>Action</th><th>Target</th><th>Details</th></tr>${logs.map((l) => `<tr><td>${when(l.createdAt)}</td><td>${esc(l.action)}</td>
      <td>${esc(l.targetType)} ${esc(l.targetId)}</td><td><code>${esc(JSON.stringify(l.details))}</code></td></tr>`).join('')}</table>`;
  });
  $app.querySelectorAll('[data-role]').forEach((b) => { b.onclick = act(async () => { await PUT(`/api/teams/${teamId}/members/${b.dataset.role}`, { role: b.dataset.to }); render(); }); });
  $app.querySelectorAll('[data-remove]').forEach((b) => { b.onclick = act(async () => { if (confirm('Remove this member from the team and all its workspaces?')) { await DEL(`/api/teams/${teamId}/members/${b.dataset.remove}`); render(); } }); });
  $app.querySelectorAll('[data-revoke]').forEach((b) => { b.onclick = act(async () => { await DEL(`/api/teams/${teamId}/invites/${b.dataset.revoke}`); render(); }); });
}

// ------------------------------------------------------------------ workspace
async function workspace(wsId) {
  const [w, syncs] = await Promise.all([GET(`/api/workspaces/${wsId}`), GET(`/api/workspaces/${wsId}/sync`)]);
  const admin = w.myRole === 'ADMIN';
  $app.innerHTML = `
    <p><a href="#/team/${w.workspace.teamId}">← Team</a></p>
    <div class="row"><h1 class="grow">${esc(w.workspace.name)}</h1>${badge(w.myRole)}</div>
    <p class="muted">${esc(w.workspace.description || '')}</p>
    <h2>Repositories</h2>
    <table><tr><th></th><th>Repo</th><th>Docs</th><th>Doc synced at</th><th>Head</th></tr>
    ${w.repos.map((r) => `<tr><td><input type="checkbox" class="syncpick" value="${r.id}"></td><td><a href="#/repo/${r.id}">${esc(r.fullName)}</a></td>
      <td>${badge(r.docStatus)}</td><td>${short(r.docSyncedSha)}</td><td>${short(r.headSha)}</td></tr>`).join('') || '<tr><td colspan="5" class="muted">No repos yet.</td></tr>'}</table>
    <div class="row" style="margin-top:8px"><button class="primary" id="sync">Sync docs (all, or the ticked repos)</button></div>
    ${admin ? `<h3>Add repository</h3><div class="row"><select id="repopick"><option value="">Load your repositories…</option></select>
      <button id="loadrepos">Load</button><button class="primary" id="addrepo">Add</button></div>` : ''}
    ${w.drafts.length ? `<h2>Open doc drafts</h2>${w.drafts.map((d) => `<div class="card row"><a class="grow" href="#/draft/${d.id}">Draft #${d.id} (rev ${d.currentRev})</a>${badge(d.source)} ${badge(d.status)}</div>`).join('')}` : ''}
    <h2>Recent syncs</h2>
    ${syncs.map((s) => `<div class="card"><div class="row"><b class="grow">Sync #${s.run.id}</b>${badge(s.run.scope)} ${badge(s.run.status)}<span class="muted">${when(s.run.createdAt)}</span></div>
      ${s.repos.map((r) => `<div class="row"><span class="grow">${esc((w.repos.find((x) => x.id === r.repoId) || {}).fullName || r.repoId)}</span>${badge(r.result)}
        <span class="muted">${short(r.fromSha)} → ${short(r.toSha)}</span>${r.error ? `<span class="muted">${esc(r.error)}</span>` : ''}</div>`).join('')}</div>`).join('') || '<p class="muted">No syncs yet.</p>'}
    <h2>Members</h2>
    <table><tr><th>Name</th><th>Role</th><th></th></tr>${w.members.map((m) => `<tr><td>${esc(m.name)}</td><td>${badge(m.role)} ${m.viaTeamAdmin ? '<span class="muted">(team admin)</span>' : ''}</td>
      <td>${admin && !m.viaTeamAdmin ? `<button data-wsrole="${m.userId}" data-to="${m.role === 'ADMIN' ? 'MEMBER' : 'ADMIN'}">Make ${m.role === 'ADMIN' ? 'member' : 'admin'}</button>
      <button class="danger" data-wsremove="${m.userId}">Remove</button>` : ''}</td></tr>`).join('')}</table>
    ${admin ? `<div class="row" style="margin-top:8px"><select id="addmember"><option value="">Add a team member…</option></select><button id="addm">Add</button></div>` : ''}`;
  on('sync', async () => {
    const ids = [...document.querySelectorAll('.syncpick:checked')].map((c) => Number(c.value));
    const r = await POST(`/api/workspaces/${wsId}/sync`, { repoIds: ids });
    waitJob(r.job, 'Docs sync', () => render());
  });
  on('loadrepos', async () => {
    const repos = await GET(`/api/workspaces/${wsId}/available-repos`);
    document.getElementById('repopick').innerHTML = repos.map((r) => `<option>${esc(r.fullName)}</option>`).join('');
  });
  on('addrepo', async () => {
    const fullName = document.getElementById('repopick').value; if (!fullName) return;
    await POST(`/api/workspaces/${wsId}/repos`, { fullName }); toast('Repo added'); render();
  });
  if (admin) {
    GET(`/api/teams/${w.workspace.teamId}`).then((t) => {
      const existing = new Set(w.members.map((m) => m.userId));
      document.getElementById('addmember').innerHTML += t.members.filter((m) => !existing.has(m.userId)).map((m) => `<option value="${m.userId}">${esc(m.name || m.logins[0])}</option>`).join('');
    }).catch(() => {});
  }
  on('addm', async () => { const userId = Number(document.getElementById('addmember').value); if (userId) { await POST(`/api/workspaces/${wsId}/members`, { userId, role: 'MEMBER' }); render(); } });
  $app.querySelectorAll('[data-wsrole]').forEach((b) => { b.onclick = act(async () => { await POST(`/api/workspaces/${wsId}/members`, { userId: Number(b.dataset.wsrole), role: b.dataset.to }); render(); }); });
  $app.querySelectorAll('[data-wsremove]').forEach((b) => { b.onclick = act(async () => { await DEL(`/api/workspaces/${wsId}/members/${b.dataset.wsremove}`); render(); }); });
}

// ------------------------------------------------------------------ repo
async function repo(repoId, tab) {
  tab = tab || 'pulls';
  const d = await GET(`/api/repos/${repoId}`);
  const r = d.repo;
  const tabs = ['pulls', 'docs', 'chat', 'gaps', 'settings', 'kit'];
  const labels = { pulls: 'Pull requests', docs: 'Design docs', chat: 'Ask the docs', gaps: 'Open questions', settings: 'Settings', kit: 'Self-sync kit' };
  $app.innerHTML = `
    <p><a href="#/ws/${r.workspaceId}">← Workspace</a></p>
    <div class="row"><h1 class="grow">${esc(r.fullName)}</h1>${badge(r.docStatus)}</div>
    <p class="muted">Docs on <code>${esc(r.docBranch || r.defaultBranch)}</code> in <code>${esc(r.docPath)}</code>, synced at ${short(r.docSyncedSha)}, head ${short(r.headSha)}</p>
    ${d.activeDraft ? `<div class="card row"><span class="grow">Docs draft #${d.activeDraft.id} is ${badge(d.activeDraft.status)}</span><a class="btn" href="#/draft/${d.activeDraft.id}">Open draft</a></div>` : ''}
    <div class="tabs">${tabs.map((t) => `<a href="#/repo/${repoId}/${t}" class="${t === tab ? 'on' : ''}">${labels[t]}</a>`).join('')}</div>
    <div id="tab"></div>`;
  const $t = document.getElementById('tab');
  const views = { pulls: repoPulls, docs: repoDocs, chat: repoChat, gaps: repoGaps, settings: repoSettings, kit: repoKit };
  await views[tab]($t, d, repoId);
}

async function repoPulls($t, d, repoId) {
  const pulls = await GET(`/api/repos/${repoId}/pulls`);
  const hasDocs = ['READY', 'DOC_OUTDATED'].includes(d.repo.docStatus);
  $t.innerHTML = `
    ${!hasDocs ? '<div class="card">No base design docs yet: only <b>Quick</b> (language-level) reviews are available. Generate docs on the Design docs tab for design-aware reviews.</div>' : ''}
    ${d.repo.docStatus === 'DOC_OUTDATED' ? '<div class="card">Docs are older than the latest commit. A full review still works (with a warning), or choose <b>Sync &amp; review</b>.</div>' : ''}
    <table><tr><th>#</th><th>Title</th><th>Author</th><th>Branch</th><th></th></tr>
    ${pulls.map((p) => `<tr><td><a href="${esc(p.url)}" target="_blank">#${p.number}</a></td><td>${esc(p.title)} ${p.draft ? badge('draft') : ''}</td><td>${esc(p.author)}</td>
      <td><code>${esc(p.headRef)}</code> → <code>${esc(p.baseRef)}</code></td>
      <td class="row"><button data-pr="${p.number}" data-mode="QUICK">Quick</button>
        ${hasDocs ? `<button class="primary" data-pr="${p.number}" data-mode="FULL">Full review</button>` : ''}
        ${d.repo.docStatus === 'DOC_OUTDATED' ? `<button data-pr="${p.number}" data-mode="FULL" data-sync="1">Sync &amp; review</button>` : ''}
        <button data-history="${p.number}">History</button></td></tr>`).join('') || '<tr><td colspan="5" class="muted">No open pull requests.</td></tr>'}</table>
    <div id="history"></div>`;
  $t.querySelectorAll('[data-pr]').forEach((b) => {
    b.onclick = act(async () => {
      const res = await POST(`/api/repos/${repoId}/pulls/${b.dataset.pr}/reviews`, { mode: b.dataset.mode, syncFirst: !!b.dataset.sync });
      waitJob(res.job, `Review of PR #${b.dataset.pr}`, () => { location.hash = `#/review/${res.review.id}`; });
    });
  });
  $t.querySelectorAll('[data-history]').forEach((b) => {
    b.onclick = act(async () => {
      const list = await GET(`/api/repos/${repoId}/pulls/${b.dataset.history}/reviews`);
      document.getElementById('history').innerHTML = `<h3>Reviews of PR #${b.dataset.history}</h3>` + (list.map((rv) => `<div class="card row"><a class="grow" href="#/review/${rv.id}">Review #${rv.id}</a>
        ${badge(rv.mode)} ${badge(rv.status)} ${badge(rv.riskLevel)}<span class="muted">${when(rv.createdAt)}</span></div>`).join('') || '<p class="muted">None yet.</p>');
    });
  });
}

async function repoDocs($t, d, repoId) {
  const docs = await GET(`/api/repos/${repoId}/docs`);
  $t.innerHTML = `
    <div class="row" style="margin:12px 0"><button id="refresh">Refresh from repo</button>
      ${!d.activeDraft ? `<button class="primary" id="generate">${docs.length ? 'Regenerate all docs' : 'Generate design docs'}</button><button id="manual">Edit docs (new draft)</button>` : ''}</div>
    <div class="split"><div class="filelist card">${docs.map((x) => `<a href="#" data-path="${esc(x.path)}">${esc(x.path)}<br><span class="muted">${esc(x.docType)}</span></a>`).join('') || '<span class="muted">No committed docs.</span>'}</div>
    <div id="docview" class="muted">Select a doc.</div></div>`;
  on('refresh', async () => { await POST(`/api/repos/${repoId}/docs/refresh`); toast('Docs index refreshed'); render(); });
  on('generate', async () => {
    const job = await POST(`/api/repos/${repoId}/docs/generate`);
    waitJob(job, 'Generating design docs', () => render());
  });
  on('manual', async () => { const dr = await POST(`/api/repos/${repoId}/docs/drafts`); location.hash = `#/draft/${dr.id}`; });
  $t.querySelectorAll('[data-path]').forEach((a) => {
    a.onclick = act(async (e) => {
      e.preventDefault();
      $t.querySelectorAll('[data-path]').forEach((x) => x.classList.remove('on')); a.classList.add('on');
      const c = await GET(`/api/repos/${repoId}/docs/content?path=${encodeURIComponent(a.dataset.path)}`);
      document.getElementById('docview').innerHTML = `<h3>${esc(c.path)}</h3><pre>${esc(c.content)}</pre>`;
    });
  });
}

async function repoChat($t, d, repoId) {
  const history = await GET(`/api/repos/${repoId}/docs/chat`);
  const draw = (list) => list.map((m) => `<div class="msg ${m.role}">${m.role === 'USER' ? 'You' : 'AI'}: <span style="white-space:pre-wrap">${esc(m.content)}</span></div>`).join('');
  $t.innerHTML = `<div class="card chat" id="chatlog">${draw(history) || '<span class="muted">Ask anything about this repo\'s design docs.</span>'}</div>
    <div class="row"><input id="q" class="grow" placeholder="e.g. How does payment call the order service?"><button class="primary" id="ask">Ask</button></div>`;
  on('ask', async () => {
    const q = document.getElementById('q'); if (!q.value.trim()) return;
    await POST(`/api/repos/${repoId}/docs/chat`, { question: q.value });
    q.value = ''; document.getElementById('chatlog').innerHTML = draw(await GET(`/api/repos/${repoId}/docs/chat`));
  });
}

async function repoGaps($t, d, repoId) {
  const gaps = await GET(`/api/repos/${repoId}/docs/gaps`);
  $t.innerHTML = gaps.map((g) => `<div class="card"><div class="row"><b class="grow">${esc(g.question)}</b>${badge(g.type)} ${badge(g.status)}</div>
    <p class="muted">${esc(g.docPath)}</p>${g.answer ? `<p>Answer: ${esc(g.answer)}</p>` : ''}
    ${g.status === 'OPEN' ? `<div class="row"><input class="grow" id="ans${g.id}" placeholder="Your answer"><button data-answer="${g.id}">Save answer</button><button data-dismiss="${g.id}">Dismiss</button></div>` : ''}</div>`).join('')
    || '<p class="muted">No open questions.</p>';
  $t.querySelectorAll('[data-answer]').forEach((b) => { b.onclick = act(async () => { await POST(`/api/gaps/${b.dataset.answer}/answer`, { answer: document.getElementById('ans' + b.dataset.answer).value }); toast('Saved. Apply answers to the docs from the draft page.'); render(); }); });
  $t.querySelectorAll('[data-dismiss]').forEach((b) => { b.onclick = act(async () => { await POST(`/api/gaps/${b.dataset.dismiss}/dismiss`); render(); }); });
}

async function repoSettings($t, d, repoId) {
  const r = d.repo;
  $t.innerHTML = `<div class="card">
    <p><label>Doc branch (empty = default branch <code>${esc(r.defaultBranch)}</code>)<br><input id="sbranch" value="${esc(r.docBranch || '')}" placeholder="e.g. design-docs"></label></p>
    <p><label>Doc folder<br><input id="spath" value="${esc(r.docPath)}"></label></p>
    <p><label>On approve<br><select id="saction"><option value="PR" ${r.docApproveAction === 'PR' ? 'selected' : ''}>Open a pull request</option>
      <option value="COMMIT" ${r.docApproveAction === 'COMMIT' ? 'selected' : ''}>Commit directly</option></select></label></p>
    <p><label>Docs maintained by<br><select id="smanaged"><option value="BOT" ${r.docManagedBy === 'BOT' ? 'selected' : ''}>This app</option>
      <option value="SELF" ${r.docManagedBy === 'SELF' ? 'selected' : ''}>The team's own AI tool (self-sync kit)</option></select></label></p>
    ${d.canAdmin ? '<button class="primary" id="save">Save settings</button> <button class="danger" id="removerepo">Remove repo</button>' : '<p class="muted">Only admins can change settings.</p>'}
    <button id="reconnect">Use my account for this repo</button></div>`;
  on('save', async () => {
    await PUT(`/api/repos/${repoId}/settings`, { docBranch: document.getElementById('sbranch').value, docPath: document.getElementById('spath').value,
      approveAction: document.getElementById('saction').value, managedBy: document.getElementById('smanaged').value });
    toast('Saved'); render();
  });
  on('reconnect', async () => { await POST(`/api/repos/${repoId}/reconnect`); toast('Repo now uses your connection'); });
  on('removerepo', async () => { if (confirm('Remove this repo from the workspace? Committed docs stay in the repo.')) { await DEL(`/api/repos/${repoId}`); location.hash = `#/ws/${r.workspaceId}`; } });
}

async function repoKit($t, d, repoId) {
  const files = await GET(`/api/repos/${repoId}/docs/self-sync-kit`);
  $t.innerHTML = '<p class="muted">Drop these into your own AI tool so the team can keep the docs in sync itself.</p>'
    + files.map((f) => `<div class="card"><b>${esc(f.path)}</b> <span class="muted">${esc(f.description)}</span><pre>${esc(f.content)}</pre></div>`).join('');
}

// ------------------------------------------------------------------ draft
async function draft(draftId) {
  const d = await GET(`/api/drafts/${draftId}`);
  const dr = d.draft;
  const active = ['OPEN', 'IN_REVIEW', 'CHANGES_REQUESTED'].includes(dr.status);
  const files = d.files.filter((f) => f.action !== 'DELETE');
  let current = files[0] ? files[0].path : null;
  const edited = {};
  $app.innerHTML = `
    <p><a href="#/repo/${d.repo.id}/docs">← ${esc(d.repo.fullName)}</a></p>
    <div class="row"><h1 class="grow">Docs draft #${dr.id}</h1>${badge(dr.source)} ${badge(dr.status)}<span class="muted">rev ${dr.currentRev}</span></div>
    <p class="muted">Commits to <code>${esc(d.repo.docBranch)}</code> / <code>${esc(d.repo.docPath)}</code> as ${esc(d.repo.approveAction === 'COMMIT' ? 'a direct commit' : 'a pull request')}.
      ${dr.reviewNote ? `<br>Review note: ${esc(dr.reviewNote)}` : ''} ${dr.commitRef ? `<br>Result: ${esc(dr.commitRef)}` : ''}</p>
    ${active ? `<div class="row">
      <button id="submit" ${dr.status === 'IN_REVIEW' ? 'disabled' : ''}>Submit for review</button>
      ${d.canApprove ? '<button id="validate">Check</button><button class="primary" id="approve">Approve &amp; commit</button><button id="changes">Request changes</button><button class="danger" id="reject">Reject</button>' : ''}
    </div>` : ''}
    <div class="split" style="margin-top:12px">
      <div><div class="filelist card" id="files"></div>
        ${active ? '<div class="row"><input id="newpath" placeholder="designs/new.md" style="width:150px"><button id="addfile">Add</button></div>' : ''}</div>
      <div id="editor"></div>
    </div>
    ${active ? `<h2>Ask the AI to change the docs</h2>
      <textarea id="instr" style="min-height:70px" placeholder="e.g. Payment retries are 3 with exponential backoff, mention it in the payment design"></textarea>
      <div class="row"><button id="propose">Propose changes</button><button id="regen">Regenerate this doc</button>
        ${d.gaps.some((g) => g.status === 'ANSWERED') ? '<button id="applygaps">Apply answered questions</button>' : ''}</div>
      <div id="proposal"></div>` : ''}
    <h2>Open questions</h2>
    ${d.gaps.map((g) => `<div class="card"><div class="row"><b class="grow">${esc(g.question)}</b>${badge(g.status)}</div><span class="muted">${esc(g.docPath)}</span>
      ${g.answer ? `<p>${esc(g.answer)}</p>` : ''}${g.status === 'OPEN' && active ? `<div class="row"><input class="grow" id="gans${g.id}"><button data-gap="${g.id}">Answer</button></div>` : ''}</div>`).join('') || '<p class="muted">None.</p>'}
    <h2>Revisions</h2>
    <table><tr><th>Rev</th><th>Change</th><th>Paths</th><th>When</th><th></th></tr>${d.revisions.map((rv) => `<tr><td>${rv.rev}</td><td>${badge(rv.changeType)}<br><span class="muted">${esc(rv.instruction || '')}</span></td>
      <td>${esc((rv.changedPaths || []).join(', '))}</td><td>${when(rv.createdAt)}</td>
      <td>${active && rv.rev < dr.currentRev ? `<button data-compare="${rv.rev}">Compare</button><button data-rollback="${rv.rev}">Roll back</button>` : ''}</td></tr>`).join('')}</table>
    <div id="compare"></div>
    <h2>Review comments</h2>
    ${d.comments.map((c) => `<div class="card"><span class="muted">${esc(c.docPath)} · rev ${c.rev} · ${when(c.createdAt)}</span> ${c.resolved ? badge('resolved') : `<button data-resolve="${c.id}">Resolve</button>`}<p>${esc(c.content)}</p></div>`).join('') || '<p class="muted">No comments.</p>'}
    <div class="row"><input id="comment" class="grow" placeholder="Comment on the current doc"><button id="addcomment">Comment</button></div>`;

  const drawFiles = () => {
    const committedOnly = d.committedPaths.filter((p) => !d.files.some((f) => f.path === p));
    document.getElementById('files').innerHTML = files.map((f) => `<a href="#" data-file="${esc(f.path)}" class="${f.path === current ? 'on' : ''}">${esc(f.path)} ${badge(f.action)}${edited[f.path] !== undefined ? ' •' : ''}</a>`).join('')
      + (committedOnly.length ? '<div class="muted" style="margin-top:8px">Unchanged committed docs</div>' + committedOnly.map((p) => `<a href="#" data-committed="${esc(p)}">${esc(p)}</a>`).join('') : '')
      + d.files.filter((f) => f.action === 'DELETE').map((f) => `<div class="muted">${esc(f.path)} (deleted)</div>`).join('');
    document.querySelectorAll('[data-file]').forEach((a) => { a.onclick = (e) => { e.preventDefault(); current = a.dataset.file; drawFiles(); drawEditor(); }; });
    document.querySelectorAll('[data-committed]').forEach((a) => {
      a.onclick = act(async (e) => {
        e.preventDefault();
        const c = await GET(`/api/repos/${d.repo.id}/docs/content?path=${encodeURIComponent(a.dataset.committed)}`);
        files.push({ path: c.path, action: 'UPDATE', content: c.content }); current = c.path; drawFiles(); drawEditor();
      });
    });
  };
  const contentOf = (p) => (edited[p] !== undefined ? edited[p] : (files.find((f) => f.path === p) || {}).content || '');
  const drawEditor = () => {
    const $e = document.getElementById('editor');
    if (!current) { $e.innerHTML = '<p class="muted">No files in this draft yet. Open a committed doc on the left to edit it.</p>'; return; }
    $e.innerHTML = `<div class="row"><b class="grow">${esc(current)}</b>${active ? '<button id="savedoc" class="primary">Save revision</button><button class="danger" id="deldoc">Delete file</button>' : ''}</div>
      <textarea class="doc" id="doctext" ${active ? '' : 'readonly'}>${esc(contentOf(current))}</textarea>
      <p class="muted">Text between <code>&lt;!-- ai-review:locked --&gt;</code> and <code>&lt;!-- /ai-review:locked --&gt;</code> is never changed by the AI.</p>`;
    document.getElementById('doctext').oninput = (e) => { edited[current] = e.target.value; };
    on('savedoc', async () => {
      const changes = {}; Object.keys(edited).forEach((p) => { changes[p] = edited[p]; });
      if (!Object.keys(changes).length) { toast('Nothing changed'); return; }
      await POST(`/api/drafts/${draftId}/revisions`, { changeType: 'USER_EDIT', files: changes }); toast('Saved'); render();
    });
    on('deldoc', async () => { if (confirm(`Delete ${current} in this draft?`)) { await POST(`/api/drafts/${draftId}/revisions`, { changeType: 'USER_EDIT', files: { [current]: null } }); render(); } });
  };
  drawFiles(); drawEditor();

  const showProposal = (p, type, instruction) => {
    const $p = document.getElementById('proposal');
    if (!p.files.length) { $p.innerHTML = `<div class="card">${esc(p.summary || 'No changes proposed.')}</div>`; return; }
    $p.innerHTML = `<div class="card"><b>${esc(p.summary || 'Proposed changes')}</b>${p.files.map((f) => `<h3>${esc(f.path)} ${f.delete ? badge('delete') : ''}</h3><div class="diff">${lineDiff(f.before, f.after)}</div>`).join('')}
      <div class="row" style="margin-top:8px"><button class="primary" id="accept">Accept as new revision</button><button id="discard">Discard</button></div></div>`;
    on('accept', async () => {
      const changes = {}; p.files.forEach((f) => { changes[f.path] = f.delete ? null : f.after; });
      await POST(`/api/drafts/${draftId}/revisions`, { changeType: type, instruction, files: changes }); toast('Revision saved'); render();
    });
    on('discard', async () => { $p.innerHTML = ''; });
  };
  on('propose', async () => {
    const instruction = document.getElementById('instr').value; if (!instruction.trim()) return;
    toast('Asking the AI…');
    showProposal(await POST(`/api/drafts/${draftId}/propose`, { instruction, paths: current ? [current] : [] }), 'AI_INSTRUCTION', instruction);
  });
  on('regen', async () => {
    if (!current) return;
    const guidance = document.getElementById('instr').value; toast('Regenerating…');
    showProposal(await POST(`/api/drafts/${draftId}/regenerate`, { path: current, guidance }), 'REGENERATE', 'Regenerate ' + current);
  });
  on('applygaps', async () => {
    const answered = d.gaps.filter((g) => g.status === 'ANSWERED');
    const instruction = 'Apply these answers from the team:\n' + answered.map((g) => `- [${g.docPath}] Q: ${g.question}\n  A: ${g.answer}`).join('\n');
    toast('Applying answers…');
    showProposal(await POST(`/api/drafts/${draftId}/propose`, { instruction, paths: [...new Set(answered.map((g) => g.docPath))] }), 'GAP_ANSWER', instruction);
  });
  on('submit', async () => { await POST(`/api/drafts/${draftId}/submit`); toast('Submitted for admin review'); render(); });
  on('validate', async () => {
    const v = await GET(`/api/drafts/${draftId}/validate`);
    toast(v.errors.length ? 'Errors: ' + v.errors.join('; ') : v.warnings.length ? 'OK with warnings: ' + v.warnings.join('; ') : 'All checks passed', v.errors.length > 0);
  });
  on('approve', async () => {
    if (!confirm('Approve and write these docs to the repository?')) return;
    const r = await POST(`/api/drafts/${draftId}/approve`); toast('Done: ' + r.commitRef); render();
  });
  on('changes', async () => { const note = prompt('What should change?'); if (note) { await POST(`/api/drafts/${draftId}/request-changes`, { note }); render(); } });
  on('reject', async () => { const note = prompt('Reason for rejecting?'); if (note !== null) { await POST(`/api/drafts/${draftId}/reject`, { note }); render(); } });
  on('addfile', async () => {
    const p = document.getElementById('newpath').value.trim(); if (!p) return;
    files.push({ path: p, action: 'CREATE', content: '' }); edited[p] = ''; current = p; drawFiles(); drawEditor();
  });
  on('addcomment', async () => { await POST(`/api/drafts/${draftId}/comments`, { docPath: current, content: document.getElementById('comment').value }); render(); });
  document.querySelectorAll('[data-gap]').forEach((b) => { b.onclick = act(async () => { await POST(`/api/gaps/${b.dataset.gap}/answer`, { answer: document.getElementById('gans' + b.dataset.gap).value }); render(); }); });
  document.querySelectorAll('[data-resolve]').forEach((b) => { b.onclick = act(async () => { await POST(`/api/comments/${b.dataset.resolve}/resolve`); render(); }); });
  document.querySelectorAll('[data-rollback]').forEach((b) => { b.onclick = act(async () => { if (confirm(`Roll back to revision ${b.dataset.rollback}? This creates a new revision.`)) { await POST(`/api/drafts/${draftId}/rollback/${b.dataset.rollback}`); render(); } }); });
  document.querySelectorAll('[data-compare]').forEach((b) => {
    b.onclick = act(async () => {
      const old = await GET(`/api/drafts/${draftId}/revisions/${b.dataset.compare}`);
      const byPath = Object.fromEntries(old.map((f) => [f.path, f.content]));
      document.getElementById('compare').innerHTML = `<h3>Revision ${b.dataset.compare} → ${dr.currentRev}</h3>` + d.files.map((f) => `<h3>${esc(f.path)}</h3><div class="diff">${lineDiff(byPath[f.path] || '', f.content || '')}</div>`).join('');
    });
  });
}

// ------------------------------------------------------------------ review
async function review(reviewId) {
  const d = await GET(`/api/reviews/${reviewId}`);
  const rv = d.review;
  $app.innerHTML = `
    <p><a href="#/repo/${d.repo.id}">← ${esc(d.repo.fullName)}</a></p>
    <div class="row"><h1 class="grow">PR #${rv.prNumber}: ${esc(rv.prTitle || '')}</h1>${badge(rv.mode)} ${badge(rv.status)} ${badge(rv.riskLevel)}</div>
    <p class="muted">${rv.model ? esc(rv.model) + ' · ' : ''}${rv.tokensUsed || 0} tokens · ${Math.round((rv.durationMs || 0) / 1000)}s · head ${short(rv.headSha)}
      ${rv.docsUsed && rv.docsUsed.length ? '<br>Docs used: ' + rv.docsUsed.map((x) => esc(x.path) + (x.fromDraft ? ' (draft)' : '')).join(', ') : ''}</p>
    ${rv.error ? `<div class="card">Failed: ${esc(rv.error)}</div>` : ''}
    ${rv.summary ? `<div class="card"><pre style="border:0;background:none;padding:0">${esc(rv.summary)}</pre></div>` : ''}
    <h2>Findings (${d.findings.length})</h2>
    ${d.findings.map((f) => `<div class="card finding ${f.severity}">
      <div class="row">${f.posted ? '' : `<input type="checkbox" class="pick" value="${f.id}" checked>`}<b class="grow">${esc(f.filePath)}:${f.startLine}</b>
        ${badge(f.severity)} ${badge(f.category)} <span class="muted">conf ${(f.confidence || 0).toFixed(2)}</span> ${f.inDiff ? '' : badge('outside diff')} ${f.posted ? badge('posted') : ''}</div>
      <p>${esc(f.message)}</p>${f.suggestion ? `<p class="muted">Suggestion: ${esc(f.suggestion)}</p>` : ''}
      ${(f.evidence || []).map((e) => `<pre>${esc(e.file)}${e.line ? ':' + e.line : ''}  ${e.verified ? '✓' : ''}\n${esc(e.snippet)}</pre>`).join('')}
      <div class="row"><button data-fb="${f.id}" data-v="UP" ${f.feedback === 'UP' ? 'disabled' : ''}>👍 Useful</button><button data-fb="${f.id}" data-v="DOWN" ${f.feedback === 'DOWN' ? 'disabled' : ''}>👎 Wrong</button></div>
    </div>`).join('') || '<p class="muted">No findings.</p>'}
    ${rv.status === 'DONE' ? '<div class="row"><label><input type="checkbox" id="withsummary" checked> Include summary</label><button class="primary" id="publish">Post selected to the PR</button></div>' : ''}`;
  on('publish', async () => {
    const ids = [...document.querySelectorAll('.pick:checked')].map((c) => Number(c.value));
    if (!confirm(`Post ${ids.length} finding(s) to PR #${rv.prNumber} under your account?`)) return;
    const r = await POST(`/api/reviews/${reviewId}/publish`, { findingIds: ids, includeSummary: document.getElementById('withsummary').checked });
    toast(`Posted ${r.posted} finding(s)`); render();
  });
  $app.querySelectorAll('[data-fb]').forEach((b) => { b.onclick = act(async () => { await POST(`/api/findings/${b.dataset.fb}/feedback`, { feedback: b.dataset.v }); render(); }); });
}

// ------------------------------------------------------------------ admin + notifications
async function admin() {
  const list = await GET('/api/admin/platforms');
  const form = (p) => `
    <div class="row"><select id="ptype"><option ${p.type === 'GITHUB' ? 'selected' : ''}>GITHUB</option></select>
      <input id="pname" placeholder="Name" value="${esc(p.name || 'GitHub')}"></div>
    <p><input id="pweb" size="40" placeholder="Web URL" value="${esc(p.webUrl || 'https://github.com')}"> <input id="papi" size="40" placeholder="API URL" value="${esc(p.apiUrl || 'https://api.github.com')}"></p>
    <p><input id="pcid" size="40" placeholder="OAuth client id" value="${esc(p.oauthClientId || '')}"> <input id="psecret" size="40" type="password" placeholder="${p.id ? 'Client secret (leave empty to keep)' : 'Client secret'}"></p>
    <p><input id="pscopes" size="40" placeholder="Scopes" value="${esc(p.oauthScopes || 'read:user,user:email,repo')}">
      <label><input type="checkbox" id="plogin" ${p.loginEnabled !== false ? 'checked' : ''}> Sign-in enabled</label>
      <label><input type="checkbox" id="penabled" ${p.enabled !== false ? 'checked' : ''}> Enabled</label></p>`;
  const read = () => ({ type: document.getElementById('ptype').value, name: document.getElementById('pname').value, webUrl: document.getElementById('pweb').value,
    apiUrl: document.getElementById('papi').value, oauthClientId: document.getElementById('pcid').value, oauthClientSecret: document.getElementById('psecret').value || null,
    oauthScopes: document.getElementById('pscopes').value, loginEnabled: document.getElementById('plogin').checked, enabled: document.getElementById('penabled').checked });
  $app.innerHTML = `<h1>Platforms</h1><p class="muted">OAuth callback URL for platform N: <code>${esc(location.origin)}/login/oauth2/code/N</code></p>
    <table><tr><th>Id</th><th>Name</th><th>Type</th><th>API</th><th>Status</th><th></th></tr>${list.map((p) => `<tr><td>${p.id}</td><td>${esc(p.name)}</td><td>${esc(p.type)}</td><td>${esc(p.apiUrl)}</td>
      <td>${p.enabled ? badge('enabled') : badge('disabled')} ${p.loginEnabled ? '' : badge('no sign-in')}</td><td><button data-edit="${p.id}">Edit</button></td></tr>`).join('')}</table>
    <div class="card" id="pform"><h3>Add platform</h3>${form({})}<button class="primary" id="psave">Save</button></div>`;
  let editing = null;
  on('psave', async () => {
    if (editing) await PUT(`/api/admin/platforms/${editing}`, read()); else await POST('/api/admin/platforms', read());
    toast('Saved'); render();
  });
  $app.querySelectorAll('[data-edit]').forEach((b) => {
    b.onclick = () => {
      editing = Number(b.dataset.edit);
      const p = list.find((x) => x.id === editing);
      document.getElementById('pform').innerHTML = `<h3>Edit ${esc(p.name)}</h3>${form(p)}<button class="primary" id="psave">Save</button>`;
      on('psave', async () => { await PUT(`/api/admin/platforms/${editing}`, read()); toast('Saved'); render(); });
    };
  });
}

async function notifications() {
  const list = await GET('/api/notifications');
  $app.innerHTML = `<div class="row"><h1 class="grow">Notifications</h1><button id="readall">Mark all read</button></div>
    ${list.map((n) => `<div class="card row" style="${n.read ? 'opacity:.6' : ''}"><div class="grow"><b>${esc(n.title)}</b><br><span class="muted">${esc(n.message || '')}</span></div>
      <span class="muted">${when(n.createdAt)}</span>${n.link ? `<a class="btn" href="${esc(n.link)}" data-read="${n.id}">Open</a>` : ''}</div>`).join('') || '<p class="muted">Nothing yet.</p>'}`;
  on('readall', async () => { await POST('/api/notifications/read-all'); render(); });
  $app.querySelectorAll('[data-read]').forEach((a) => { a.addEventListener('click', () => { POST(`/api/notifications/${a.dataset.read}/read`).catch(() => {}); }); });
}
