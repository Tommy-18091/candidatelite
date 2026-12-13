import Route from '@ember/routing/route';
import { service } from '@ember/service';
import { homeRouteFor } from 'candidatelite-ui/utils/access';

/** "/" sends HR to the dashboard and recruiters to the candidate form. */
export default class HomeRoute extends Route {
  @service session;
  @service router;

  beforeModel() {
    this.router.replaceWith(homeRouteFor(this.session.role));
  }
}
