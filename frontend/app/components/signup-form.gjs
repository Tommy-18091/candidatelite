import Component from '@glimmer/component';
import { tracked } from '@glimmer/tracking';
import { service } from '@ember/service';
import { on } from '@ember/modifier';
import { LinkTo } from '@ember/routing';
import FormField from './form-field';

const USERNAME = /^[A-Za-z0-9._-]{3,50}$/;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

/**
 * Creates an account and a new organization (the user becomes its ADMIN).
 * Client checks are only for quick feedback; the server validates everything again.
 */
export default class SignupForm extends Component {
  @service session;
  @service router;

  @tracked fullName = '';
  @tracked username = '';
  @tracked email = '';
  @tracked organizationName = '';
  @tracked password = '';
  @tracked confirmPassword = '';
  @tracked fieldErrors = {};
  @tracked error = null;
  @tracked busy = false;

  update = (field) => (event) => {
    this[field] = event.target.value;
  };

  validate() {
    const e = {};
    if (!this.fullName.trim()) e.fullName = 'Enter your name';
    if (!USERNAME.test(this.username.trim()))
      e.username = "Use 3-50 letters, digits, '.', '_' or '-'";
    if (!EMAIL.test(this.email.trim())) e.email = 'Enter a valid email address';
    if (this.organizationName.trim().length < 2)
      e.organizationName = 'Enter your company name';
    if (this.password.length < 8) e.password = 'Must be at least 8 characters';
    else if (new TextEncoder().encode(this.password).length > 72)
      e.password = 'Must be at most 72 bytes';
    if (this.confirmPassword !== this.password)
      e.confirmPassword = 'Passwords do not match';
    return e;
  }

  submit = async (event) => {
    event.preventDefault();
    this.error = null;
    this.fieldErrors = this.validate();
    if (Object.keys(this.fieldErrors).length) return;

    this.busy = true;
    try {
      await this.session.signup({
        fullName: this.fullName.trim(),
        username: this.username.trim(),
        email: this.email.trim(),
        organizationName: this.organizationName.trim(),
        password: this.password,
      });
      this.router.transitionTo('authenticated.home');
    } catch (e) {
      this.fieldErrors = e.fields ?? {};
      this.error =
        e.status === 409 ? 'Some details are already in use.' : e.message;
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
        @id="su-fullname"
        @label="Full name"
        @value={{this.fullName}}
        @onInput={{this.update "fullName"}}
        @error={{this.fieldErrors.fullName}}
        @autocomplete="name"
      />

      <div class="form__row">
        <FormField
          @id="su-username"
          @label="Username"
          @value={{this.username}}
          @onInput={{this.update "username"}}
          @error={{this.fieldErrors.username}}
          @autocomplete="username"
        />
        <FormField
          @id="su-email"
          @label="Work email"
          @type="email"
          @value={{this.email}}
          @onInput={{this.update "email"}}
          @error={{this.fieldErrors.email}}
          @autocomplete="email"
        />
      </div>

      <FormField
        @id="su-org"
        @label="Company name"
        @value={{this.organizationName}}
        @onInput={{this.update "organizationName"}}
        @error={{this.fieldErrors.organizationName}}
        @autocomplete="organization"
        @hint="A private workspace is created for your company."
      />

      <div class="form__row">
        <FormField
          @id="su-password"
          @label="Password"
          @type="password"
          @value={{this.password}}
          @onInput={{this.update "password"}}
          @error={{this.fieldErrors.password}}
          @autocomplete="new-password"
          @hint="At least 8 characters"
        />
        <FormField
          @id="su-confirm"
          @label="Confirm password"
          @type="password"
          @value={{this.confirmPassword}}
          @onInput={{this.update "confirmPassword"}}
          @error={{this.fieldErrors.confirmPassword}}
          @autocomplete="new-password"
        />
      </div>

      <button
        class="btn btn--primary btn--block"
        type="submit"
        disabled={{this.busy}}
      >
        {{if this.busy "Creating your workspace…" "Create HR account"}}
      </button>

      <p class="form__switch">Already have an account?
        <LinkTo @route="login">Sign in</LinkTo></p>
    </form>
  </template>
}
