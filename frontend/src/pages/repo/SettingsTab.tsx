import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { api } from '../../api/endpoints';
import type { DocApproveAction, DocManagedBy } from '../../api/types';
import { useAction } from '../../components/hooks';
import { Card } from '../../components/ui';
import type { TabProps } from './types';

export function SettingsTab({ detail, reload }: TabProps) {
  const repo = detail.repo;
  const navigate = useNavigate();
  const { busy, run } = useAction();
  const [docBranch, setDocBranch] = useState(repo.docBranch ?? '');
  const [docPath, setDocPath] = useState(repo.docPath);
  const [approveAction, setApproveAction] = useState<DocApproveAction>(repo.docApproveAction);
  const [managedBy, setManagedBy] = useState<DocManagedBy>(repo.docManagedBy);
  const disabled = !detail.canAdmin;

  return (
    <Card>
      <p><label>Doc branch (empty = default branch <code>{repo.defaultBranch}</code>)<br />
        <input disabled={disabled} value={docBranch} placeholder="e.g. design-docs" onChange={(e) => setDocBranch(e.target.value)} /></label></p>
      <p><label>Doc folder<br /><input disabled={disabled} value={docPath} onChange={(e) => setDocPath(e.target.value)} /></label></p>
      <p><label>On approve<br />
        <select disabled={disabled} value={approveAction} onChange={(e) => setApproveAction(e.target.value as DocApproveAction)}>
          <option value="PR">Open a pull request</option>
          <option value="COMMIT">Commit directly</option>
        </select></label></p>
      <p><label>Docs maintained by<br />
        <select disabled={disabled} value={managedBy} onChange={(e) => setManagedBy(e.target.value as DocManagedBy)}>
          <option value="BOT">This app</option>
          <option value="SELF">The team's own AI tool (self-sync kit)</option>
        </select></label></p>
      <div className="row">
        {detail.canAdmin ? (
          <>
            <button className="primary" disabled={busy}
              onClick={() => run(() => api.repoSettings(repo.id, { docBranch, docPath, approveAction, managedBy }), 'Saved').then(reload)}>
              Save settings
            </button>
            <button className="danger" disabled={busy} onClick={() => {
              if (confirm('Remove this repo from the workspace? Committed docs stay in the repo.')) {
                void run(() => api.removeRepo(repo.id)).then(() => navigate(`/ws/${repo.workspaceId}`));
              }
            }}>Remove repo</button>
          </>
        ) : <span className="muted">Only admins can change settings.</span>}
        <button disabled={busy} onClick={() => run(() => api.reconnect(repo.id), 'Repo now uses your connection')}>Use my account for this repo</button>
      </div>
    </Card>
  );
}
