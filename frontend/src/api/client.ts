// Fetch wrapper for a separately hosted client:
// - every call goes to API_URL with credentials so the API's session cookie is sent cross-origin;
// - the CSRF token comes from GET /api/public/csrf (the API's cookie is not readable from this origin)
//   and is sent back as X-XSRF-TOKEN on every write.
import { API_URL } from '../config';

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

let onUnauthorized: () => void = () => {};
let csrf: Promise<string> | null = null;

export function setUnauthorizedHandler(fn: () => void) {
  onUnauthorized = fn;
}

export const apiUrl = (path: string) => `${API_URL}${path}`;

function csrfToken(refresh = false): Promise<string> {
  if (!csrf || refresh) {
    csrf = fetch(apiUrl('/api/public/csrf'), { credentials: 'include' })
      .then((r) => (r.ok ? r.json() : { token: '' }))
      .then((d: { token: string }) => d.token)
      .catch(() => '');
  }
  return csrf;
}

/** Call after login/logout: the API rotates the token when the session changes. */
export function resetCsrf() {
  csrf = null;
}

async function send(method: string, path: string, body: unknown, refreshCsrf: boolean): Promise<Response> {
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (method !== 'GET') headers['X-XSRF-TOKEN'] = await csrfToken(refreshCsrf);
  return fetch(apiUrl(path), {
    method,
    credentials: 'include',
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  let res = await send(method, path, body, false);
  if (res.status === 403 && method !== 'GET') {
    // stale CSRF token (e.g. rotated after sign-in): refresh once and retry
    res = await send(method, path, body, true);
  }
  if (res.status === 401) {
    onUnauthorized();
    throw new ApiError(401, 'Please sign in');
  }
  const text = await res.text();
  const data = text ? JSON.parse(text) : null;
  if (!res.ok) {
    throw new ApiError(res.status, (data && (data.error || data.message)) || res.statusText);
  }
  return data as T;
}

export const http = {
  get: <T>(path: string) => request<T>('GET', path),
  post: <T>(path: string, body: unknown = {}) => request<T>('POST', path, body),
  put: <T>(path: string, body: unknown = {}) => request<T>('PUT', path, body),
  del: <T>(path: string) => request<T>('DELETE', path),
};

export async function logout() {
  await fetch(apiUrl('/logout'), {
    method: 'POST',
    credentials: 'include',
    headers: { 'X-XSRF-TOKEN': await csrfToken() },
    redirect: 'manual',
  }).catch(() => undefined);
  resetCsrf();
}
