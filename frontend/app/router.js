import EmberRouter from '@embroider/router';
import config from 'candidatelite-ui/config/environment';

export default class Router extends EmberRouter {
  location = config.locationType;
  rootURL = config.rootURL;
}

Router.map(function () {
  // Public
  this.route('login');
  this.route('signup');

  // Everything below requires a server-validated session (see routes/authenticated.js).
  // Which role may open which page: see utils/access.js (checked in routes/authenticated.js).
  this.route('authenticated', { path: '' }, function () {
    this.route('home', { path: '/' });
    this.route('change-password');
    this.route('dashboard');
    this.route('candidates', function () {
      this.route('new');
      this.route('candidate', { path: '/:candidate_id' });
    });
    this.route('settings', function () {
      this.route('recruiters');
      this.route('teams');
      this.route('jobs');
      this.route('password');
    });
  });

  this.route('not-found', { path: '/*path' });
});
