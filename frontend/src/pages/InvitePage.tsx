import { useEffect, useState } from 'react';
import { Navigate, useParams } from 'react-router-dom';
import { api } from '../api/endpoints';
import { useAuth } from '../components/Auth';
import { Loading } from '../components/ui';

export function InvitePage() {
  const { token = '' } = useParams();
  const { refresh } = useAuth();
  const [teamId, setTeamId] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    api.acceptInvite(token)
      .then(async (r) => { await refresh(); setTeamId(r.teamId); })
      .catch((e: Error) => setError(e.message));
  }, [token, refresh]);
  if (teamId) return <Navigate to={`/team/${teamId}`} replace />;
  return <Loading error={error} />;
}
