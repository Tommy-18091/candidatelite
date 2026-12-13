import Route from '@ember/routing/route';
import { service } from '@ember/service';

/** Public page; an already signed-in user is sent to the app. */
export default class PublicRoute extends Route {
  @service session;
  @service router;

  beforeModel() {
    if (this.session.isAuthenticated) {
      this.router.transitionTo('authenticated.home');
    }
  }
}
