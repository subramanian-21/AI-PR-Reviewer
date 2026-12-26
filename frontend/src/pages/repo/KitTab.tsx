import { api } from '../../api/endpoints';
import { useToast } from '../../components/Toast';
import { useLoad } from '../../components/hooks';
import { Card, Loading } from '../../components/ui';
import type { TabProps } from './types';

export function KitTab({ detail }: TabProps) {
  const kit = useLoad(() => api.selfSyncKit(detail.repo.id), [detail.repo.id]);
  const toast = useToast();
  if (!kit.data) return <Loading error={kit.error} />;
  return (
    <>
      <p className="muted">Drop these into your own AI tool so the team can keep the docs in sync itself.</p>
      {kit.data.map((f) => (
        <Card key={f.path}>
          <div className="row">
            <b className="grow">{f.path}</b>
            <span className="muted">{f.description}</span>
            <button onClick={() => navigator.clipboard.writeText(f.content).then(() => toast('Copied'))}>Copy</button>
          </div>
          <pre>{f.content}</pre>
        </Card>
      ))}
    </>
  );
}
