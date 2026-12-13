import Controller from '@ember/controller';
import { service } from '@ember/service';

/** Exposes the session to the authenticated layout template. */
export default class AuthenticatedController extends Controller {
  @service session;
}
