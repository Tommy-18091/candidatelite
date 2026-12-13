import Route from '@ember/routing/route';
import { service } from '@ember/service';
import { canOpen, homeRouteFor } from 'candidatelite-ui/utils/access';

/**
 * Strict session lock: every transition into a protected route re-checks the session with
 * GET /api/auth/me. No valid session -> /login. Nothing protected renders before this passes.
 * Then: change a temporary password first (D-102), and keep each role on the pages it may use (D-113).
 */
export default class AuthenticatedRoute extends Route {
  @service session;
  @service router;

  async beforeModel(transition) {
    if (!(await this.session.validate())) {
      this.router.transitionTo('login');
      return;
    }
    const target = transition.to?.name;
    if (this.session.mustChangePassword) {
      if (target !== 'authenticated.change-password') {
        this.router.transitionTo('authenticated.change-password');
      }
      return;
    }
    if (!canOpen(this.session.role, target)) {
      this.router.transitionTo(homeRouteFor(this.session.role));
    }
  }
}
