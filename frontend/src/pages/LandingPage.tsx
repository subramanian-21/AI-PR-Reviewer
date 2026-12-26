import { apiUrl } from '../api/client';
import { api } from '../api/endpoints';
import { useLoad } from '../components/hooks';

export function LandingPage() {
  const { data: platforms } = useLoad(() => api.loginOptions(), []);
  const loginError = new URLSearchParams(window.location.search).has('loginError');
  return (
    <div className="landing">
      <h1>AI PR Reviewer</h1>
      <p className="muted">Pull request reviews that understand your design docs.</p>
      {loginError && <p className="card">Sign-in failed. Please try again.</p>}
      {platforms === null ? null : platforms.length ? (
        platforms.map((p) => (
          <a key={p.id} className="btn" href={apiUrl(`/oauth2/authorization/${p.id}`)}>Sign in with {p.name}</a>
        ))
      ) : (
        <p>No sign-in platform is configured yet. Set BOOTSTRAP_GITHUB_CLIENT_ID / SECRET and restart.</p>
      )}
    </div>
  );
}
