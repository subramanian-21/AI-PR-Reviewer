import { api } from '../api/endpoints';
import { useAction, useLoad } from '../components/hooks';
import { Card, Empty, Loading, when } from '../components/ui';

export function NotificationsPage() {
  const { data, error, reload } = useLoad(() => api.notifications(), []);
  const { run } = useAction();
  if (!data) return <Loading error={error} />;
  return (
    <>
      <div className="row">
        <h1 className="grow">Notifications</h1>
        <button onClick={() => run(api.markAllRead).then(reload)}>Mark all read</button>
      </div>
      {data.length ? data.map((n) => (
        <Card key={n.id} className="row">
          <div className="grow" style={{ opacity: n.read ? 0.6 : 1 }}>
            <b>{n.title}</b><br /><span className="muted">{n.message}</span>
          </div>
          <span className="muted">{when(n.createdAt)}</span>
          {n.link && <a className="btn" href={n.link} onClick={() => void api.markRead(n.id).catch(() => {})}>Open</a>}
        </Card>
      )) : <Empty>Nothing yet.</Empty>}
    </>
  );
}
