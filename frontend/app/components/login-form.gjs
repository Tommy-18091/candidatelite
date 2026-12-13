import Component from '@glimmer/component';
import { tracked } from '@glimmer/tracking';
import { service } from '@ember/service';
import { on } from '@ember/modifier';
import { LinkTo } from '@ember/routing';
import FormField from './form-field';

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

export default class LoginForm extends Component {
  @service session;
  @service router;

  @tracked email = '';
  @tracked password = '';
  @tracked fieldErrors = {};
  @tracked error = null;
  @tracked busy = false;

  update = (field) => (event) => {
    this[field] = event.target.value;
  };

  submit = async (event) => {
    event.preventDefault();
    const errors = {};
    if (!EMAIL.test(this.email.trim()))
      errors.email = 'Enter the email address you signed up with';
    if (!this.password) errors.password = 'Enter your password';
    this.fieldErrors = errors;
    this.error = null;
    if (Object.keys(errors).length) return;

    this.busy = true;
    try {
      await this.session.login(this.email.trim(), this.password);
      this.router.transitionTo('authenticated.home');
    } catch (e) {
      this.password = '';
      this.fieldErrors = e.fields ?? {};
      this.error = e.message;
    } finally {
      this.busy = false;
    }
  };

  <template>
    <form class="form" novalidate {{on "submit" this.submit}}>
      {{#if this.error}}
        <div class="alert alert--error" role="alert">{{this.error}}</div>
      {{/if}}

      <FormField
        @id="login-email"
        @label="Email"
        @type="email"
        @value={{this.email}}
        @onInput={{this.update "email"}}
        @error={{this.fieldErrors.email}}
        @autocomplete="email"
      />
      <FormField
        @id="login-password"
        @label="Password"
        @type="password"
        @value={{this.password}}
        @onInput={{this.update "password"}}
        @error={{this.fieldErrors.password}}
        @autocomplete="current-password"
      />

      <button
        class="btn btn--primary btn--block"
        type="submit"
        disabled={{this.busy}}
      >
        {{if this.busy "Signing in…" "Sign in"}}
      </button>

      <p class="form__switch">HR, new to CandidateLite?
        <LinkTo @route="signup">Sign up as HR</LinkTo></p>
      <p class="form__switch form__switch--note">Recruiters: use the email and
        temporary password your HR gave you.</p>
    </form>
  </template>
}
