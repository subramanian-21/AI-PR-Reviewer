import { Link, Navigate } from 'react-router-dom';
import { useAuth } from '../components/Auth';
import { Badge, Card, Empty } from '../components/ui';

export function HomePage() {
  const { me } = useAuth();
  const teams = me?.teams ?? [];
  if (teams.length === 1) return <Navigate to={`/team/${teams[0].id}`} replace />;
  return (
    <>
      <h1>Your teams</h1>
      {teams.length ? teams.map((t) => (
        <Card key={t.id}><Link to={`/team/${t.id}`}><b>{t.name}</b></Link> <Badge value={t.role} /></Card>
      )) : <Empty>No team yet.</Empty>}
    </>
  );
}
