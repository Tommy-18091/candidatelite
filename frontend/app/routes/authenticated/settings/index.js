import Route from '@ember/routing/route';
import { service } from '@ember/service';

/** Settings opens on Recruiters for HR and on Password for recruiters. */
export default class SettingsIndexRoute extends Route {
  @service session;
  @service router;

  beforeModel() {
    this.router.replaceWith(
      this.session.isHr
        ? 'authenticated.settings.recruiters'
        : 'authenticated.settings.password',
    );
  }
}
