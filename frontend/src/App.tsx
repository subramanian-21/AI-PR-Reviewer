import { createHashRouter, Navigate, RouterProvider } from 'react-router-dom';
import { AuthProvider, useAuth } from './components/Auth';
import { Layout } from './components/Layout';
import { ToastProvider } from './components/Toast';
import { Loading } from './components/ui';
import { AdminPage } from './pages/AdminPage';
import { DraftPage } from './pages/DraftPage';
import { HomePage } from './pages/HomePage';
import { InvitePage } from './pages/InvitePage';
import { LandingPage } from './pages/LandingPage';
import { NotificationsPage } from './pages/NotificationsPage';
import { RepoPage } from './pages/repo/RepoPage';
import { ReviewPage } from './pages/ReviewPage';
import { TeamPage } from './pages/TeamPage';
import { WorkspacePage } from './pages/WorkspacePage';

// Hash routes keep server links (notifications use "#/draft/5") working without SPA fallback config.
function Gate({ children }: { children: React.ReactNode }) {
  const { me, loading } = useAuth();
  if (loading) return <Loading />;
  return me ? <>{children}</> : <LandingPage />;
}

const router = createHashRouter([
  {
    element: <Layout />,
    children: [
      { path: '/', element: <Gate><HomePage /></Gate> },
      { path: '/team/:teamId', element: <Gate><TeamPage /></Gate> },
      { path: '/ws/:wsId', element: <Gate><WorkspacePage /></Gate> },
      { path: '/repo/:repoId', element: <Gate><RepoPage /></Gate> },
      { path: '/repo/:repoId/:tab', element: <Gate><RepoPage /></Gate> },
      { path: '/draft/:draftId', element: <Gate><DraftPage /></Gate> },
      { path: '/review/:reviewId', element: <Gate><ReviewPage /></Gate> },
      { path: '/admin', element: <Gate><AdminPage /></Gate> },
      { path: '/notifications', element: <Gate><NotificationsPage /></Gate> },
      { path: '/invite/:token', element: <Gate><InvitePage /></Gate> },
      { path: '*', element: <Navigate to="/" replace /> },
    ],
  },
]);

export function App() {
  return (
    <ToastProvider>
      <AuthProvider>
        <RouterProvider router={router} />
      </AuthProvider>
    </ToastProvider>
  );
}
