import { Link, NavLink, useParams } from 'react-router-dom';
import { api } from '../../api/endpoints';
import { useLoad } from '../../components/hooks';
import { Badge, Card, Loading, short } from '../../components/ui';
import { ChatTab } from './ChatTab';
import { DocsTab } from './DocsTab';
import { GapsTab } from './GapsTab';
import { KitTab } from './KitTab';
import { PullsTab } from './PullsTab';
import { SettingsTab } from './SettingsTab';

const TABS = {
  pulls: 'Pull requests',
  docs: 'Design docs',
  chat: 'Ask the docs',
  gaps: 'Open questions',
  settings: 'Settings',
  kit: 'Self-sync kit',
} as const;
type Tab = keyof typeof TABS;

export function RepoPage() {
  const params = useParams();
  const repoId = Number(params.repoId);
  const tab: Tab = params.tab && params.tab in TABS ? (params.tab as Tab) : 'pulls';
  const detail = useLoad(() => api.repo(repoId), [repoId]);
  if (!detail.data) return <Loading error={detail.error} />;
  const { repo, activeDraft } = detail.data;
  const props = { detail: detail.data, reload: detail.reload };

  return (
    <>
      <p><Link to={`/ws/${repo.workspaceId}`}>← Workspace</Link></p>
      <div className="row">
        <h1 className="grow">{repo.fullName}</h1>
        <Badge value={repo.docStatus} />
      </div>
      <p className="muted">
        Docs on <code>{repo.docBranch || repo.defaultBranch}</code> in <code>{repo.docPath}</code>, synced at {short(repo.docSyncedSha)}, head {short(repo.headSha)}
      </p>
      {activeDraft && (
        <Card className="row">
          <span className="grow">Docs draft #{activeDraft.id} is <Badge value={activeDraft.status} /></span>
          <Link className="btn" to={`/draft/${activeDraft.id}`}>Open draft</Link>
        </Card>
      )}
      <div className="tabs">
        {(Object.keys(TABS) as Tab[]).map((t) => (
          <NavLink key={t} to={`/repo/${repoId}/${t}`} className={t === tab ? 'on' : ''}>{TABS[t]}</NavLink>
        ))}
      </div>
      {tab === 'pulls' && <PullsTab {...props} />}
      {tab === 'docs' && <DocsTab {...props} />}
      {tab === 'chat' && <ChatTab {...props} />}
      {tab === 'gaps' && <GapsTab {...props} />}
      {tab === 'settings' && <SettingsTab {...props} />}
      {tab === 'kit' && <KitTab {...props} />}
    </>
  );
}
