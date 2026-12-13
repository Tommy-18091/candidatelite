import Route from '@ember/routing/route';
import { service } from '@ember/service';

export default class ApplicationRoute extends Route {
  @service session;

  async beforeModel() {
    // Learn on boot whether the browser already holds a valid server session.
    await this.session.validate();
    this.session.startWatching();
  }
}
