import { Link, Outlet } from 'react-router-dom';
import { logout } from '../api/client';
import { useAuth } from './Auth';

export function Layout() {
  const { me, refresh } = useAuth();
  const signOut = async () => {
    await logout();
    await refresh();
    window.location.hash = '#/';
  };
  return (
    <>
      <header className="top">
        <Link to="/" className="brand">AI PR Reviewer</Link>
        {me && (
          <nav id="nav">
            {me.systemAdmin && <Link to="/admin">Admin</Link>}
            <Link to="/notifications">Notifications</Link>
            <span className="muted">{me.login}</span>
            <button onClick={signOut}>Sign out</button>
          </nav>
        )}
      </header>
      <main>
        <Outlet />
      </main>
    </>
  );
}
