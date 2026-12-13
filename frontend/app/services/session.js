import Service, { service } from '@ember/service';
import { tracked } from '@glimmer/tracking';

const PUBLIC_ROUTES = ['login', 'signup'];

/**
 * Client-side view of the server's HttpSession. The server is the source of truth:
 * this is refreshed from GET /api/auth/me and cleared on any 401.
 */
export default class SessionService extends Service {
  @service api;
  @service router;

  @tracked user = null;
  @tracked activeTenant = null;
  @tracked csrfToken = null;

  #watching = false;

  /**
   * Signed in AND linked to a company. The server always sends the company with the user;
   * without one (access removed) the session is of no use, so it counts as signed out.
   */
  get isAuthenticated() {
    return this.user !== null && this.activeTenant !== null;
  }

  /** 'ADMIN' (HR) or 'RECRUITER' in the active organization. */
  get role() {
    return this.activeTenant?.role ?? null;
  }

  get isHr() {
    return this.role === 'ADMIN';
  }

  /** A recruiter's temporary password must be changed before anything else (D-102). */
  get mustChangePassword() {
    return this.user?.mustChangePassword === true;
  }

  get isOnPublicRoute() {
    return PUBLIC_ROUTES.includes(this.router.currentRouteName);
  }

  /** Asks the server whether the session is still valid. Never throws. */
  async validate() {
    try {
      this.#apply(await this.api.get('/api/auth/me'));
    } catch {
      this.clear();
    }
    return this.isAuthenticated;
  }

  async login(email, password) {
    this.#apply(await this.api.post('/api/auth/login', { email, password }));
  }

  async signup(details) {
    this.#apply(await this.api.post('/api/auth/signup', details));
  }

  async changePassword(currentPassword, newPassword) {
    this.#apply(
      await this.api.post('/api/auth/change-password', {
        currentPassword,
        newPassword,
      }),
    );
  }

  async logout() {
    try {
      await this.api.post('/api/auth/logout');
    } finally {
      this.clear();
      this.router.transitionTo('login');
    }
  }

  clear() {
    this.user = null;
    this.activeTenant = null;
    this.csrfToken = null;
  }

  /**
   * Re-validates when the tab becomes visible again, so a session that expired or was
   * cleared while the user was away locks the UI immediately, not on the next click.
   */
  startWatching() {
    if (this.#watching || typeof document === 'undefined') {
      return;
    }
    this.#watching = true;
    document.addEventListener('visibilitychange', async () => {
      if (document.visibilityState === 'visible' && this.isAuthenticated) {
        if (!(await this.validate())) {
          this.router.transitionTo('login');
        }
      }
    });
  }

  #apply(data) {
    this.user = data?.user ?? null;
    this.activeTenant = data?.activeTenant ?? null;
    this.csrfToken = data?.csrfToken ?? null;
  }
}
