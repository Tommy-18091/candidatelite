import Service, { service } from '@ember/service';
import ApiError from 'candidatelite-ui/utils/api-error';

const SAFE_METHODS = ['GET', 'HEAD'];

/**
 * The only place the UI talks to the backend.
 * - Sends the JSESSIONID cookie (credentials: 'include'); the cookie itself is HttpOnly.
 * - Adds the X-CSRF-Token header to state-changing requests.
 * - Any 401 means the server-side session is gone: clear local state and lock onto /login.
 */
export default class ApiService extends Service {
  @service session;
  @service router;

  get(path) {
    return this.request('GET', path);
  }

  post(path, body) {
    return this.request('POST', path, body);
  }

  put(path, body) {
    return this.request('PUT', path, body);
  }

  delete(path) {
    return this.request('DELETE', path);
  }

  async request(method, path, body) {
    const headers = { Accept: 'application/json' };
    if (body !== undefined) {
      headers['Content-Type'] = 'application/json';
    }
    if (!SAFE_METHODS.includes(method) && this.session.csrfToken) {
      headers['X-CSRF-Token'] = this.session.csrfToken;
    }

    let response;
    try {
      response = await fetch(path, {
        method,
        headers,
        credentials: 'include',
        body: body === undefined ? undefined : JSON.stringify(body),
      });
    } catch {
      throw new ApiError(0, {
        error: {
          code: 'NETWORK',
          message: 'Cannot reach the server. Check your connection.',
        },
      });
    }

    const text = await response.text();
    let json = null;
    try {
      json = text ? JSON.parse(text) : null;
    } catch {
      json = null;
    }

    // /api/auth/me is the session check itself: its callers decide where to go. Redirecting
    // here would also send a fresh visit to /signup to /login, because at boot no route is
    // active yet, so the public route cannot be recognised.
    if (
      response.status === 401 &&
      !path.startsWith('/api/auth/login') &&
      path !== '/api/auth/me'
    ) {
      this.session.clear();
      if (!this.session.isOnPublicRoute) {
        this.router.transitionTo('login');
      }
    }
    if (!response.ok) {
      throw new ApiError(response.status, json);
    }
    return json?.data ?? null;
  }
}
