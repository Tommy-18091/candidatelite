import Component from '@glimmer/component';
import { tracked } from '@glimmer/tracking';
import { service } from '@ember/service';
import { on } from '@ember/modifier';
import FormField from './form-field';

/**
 * Changes the signed-in user's password. Used for the forced change after a temporary
 * password (D-102) and under Settings. Calls @onChanged after success.
 */
export default class ChangePasswordForm extends Component {
  @service session;

  @tracked currentPassword = '';
  @tracked newPassword = '';
  @tracked confirmPassword = '';
  @tracked fieldErrors = {};
  @tracked error = null;
  @tracked saved = false;
  @tracked busy = false;

  update = (field) => (event) => {
    this[field] = event.target.value;
  };

  submit = async (event) => {
    event.preventDefault();
    this.error = null;
    this.saved = false;
    const e = {};
    if (!this.currentPassword) e.currentPassword = 'Required';
    if (this.newPassword.length < 8)
      e.newPassword = 'Must be at least 8 characters';
    if (this.confirmPassword !== this.newPassword)
      e.confirmPassword = 'Passwords do not match';
    this.fieldErrors = e;
    if (Object.keys(e).length) return;

    this.busy = true;
    try {
      await this.session.changePassword(this.currentPassword, this.newPassword);
      this.currentPassword = this.newPassword = this.confirmPassword = '';
      this.saved = true;
      this.args.onChanged?.();
    } catch (err) {
      this.fieldErrors = err.fields ?? {};
      this.error = Object.keys(this.fieldErrors).length ? null : err.message;
    } finally {
      this.busy = false;
    }
  };

  <template>
    <form class="form card" novalidate {{on "submit" this.submit}}>
      {{#if this.error}}
        <div class="alert alert--error" role="alert">{{this.error}}</div>
      {{/if}}
      {{#if this.saved}}
        <div class="alert alert--success" role="status">Password changed.</div>
      {{/if}}
      <FormField
        @id="cp-current"
        @label={{if @temporary "Temporary password" "Current password"}}
        @type="password"
        @value={{this.currentPassword}}
        @onInput={{this.update "currentPassword"}}
        @error={{this.fieldErrors.currentPassword}}
        @autocomplete="current-password"
      />
      <FormField
        @id="cp-new"
        @label="New password"
        @type="password"
        @value={{this.newPassword}}
        @onInput={{this.update "newPassword"}}
        @error={{this.fieldErrors.newPassword}}
        @autocomplete="new-password"
        @hint="At least 8 characters"
      />
      <FormField
        @id="cp-confirm"
        @label="Confirm new password"
        @type="password"
        @value={{this.confirmPassword}}
        @onInput={{this.update "confirmPassword"}}
        @error={{this.fieldErrors.confirmPassword}}
        @autocomplete="new-password"
      />
      <div class="form__actions">
        <button class="btn btn--primary" type="submit" disabled={{this.busy}}>
          {{if this.busy "Saving…" "Change password"}}
        </button>
      </div>
    </form>
  </template>
}
