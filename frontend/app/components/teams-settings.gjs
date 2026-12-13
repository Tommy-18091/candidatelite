import Component from '@glimmer/component';
import { tracked } from '@glimmer/tracking';
import { service } from '@ember/service';
import { on } from '@ember/modifier';
import FormField from './form-field';

/** HR: list and create teams (D-106). */
export default class TeamsSettings extends Component {
  @service api;

  @tracked teams = [];
  @tracked loading = true;
  @tracked name = '';
  @tracked fieldErrors = {};
  @tracked error = null;
  @tracked busy = false;

  constructor(owner, args) {
    super(owner, args);
    this.load();
  }

  async load() {
    try {
      this.teams = await this.api.get('/api/teams');
    } catch (e) {
      this.error = e.message;
    } finally {
      this.loading = false;
    }
  }

  input = (e) => (this.name = e.target.value);

  create = async (event) => {
    event.preventDefault();
    this.error = null;
    this.fieldErrors = {};
    if (this.name.trim().length < 2) {
      this.fieldErrors = { name: 'Use at least 2 characters' };
      return;
    }
    this.busy = true;
    try {
      await this.api.post('/api/teams', { name: this.name.trim() });
      this.name = '';
      await this.load();
    } catch (e) {
      this.fieldErrors = e.fields ?? {};
      this.error = Object.keys(this.fieldErrors).length ? null : e.message;
    } finally {
      this.busy = false;
    }
  };

  <template>
    <div class="split">
      <div class="card">
        <h2 class="card__title">Teams</h2>
        {{#if this.loading}}
          <p class="muted">Loading…</p>
        {{else}}
          <table class="table">
            <thead><tr><th>Name</th><th>Recruiters</th></tr></thead>
            <tbody>
              {{#each this.teams as |t|}}
                <tr><td>{{t.name}}</td><td>{{t.memberCount}}</td></tr>
              {{else}}
                <tr><td colspan="2" class="muted">No teams yet.</td></tr>
              {{/each}}
            </tbody>
          </table>
        {{/if}}
      </div>
      <form class="card form" novalidate {{on "submit" this.create}}>
        <h2 class="card__title">New team</h2>
        {{#if this.error}}<div
            class="alert alert--error"
            role="alert"
          >{{this.error}}</div>{{/if}}
        <FormField
          @id="team-name"
          @label="Team name"
          @value={{this.name}}
          @onInput={{this.input}}
          @error={{this.fieldErrors.name}}
        />
        <div class="form__actions">
          <button
            class="btn btn--primary"
            type="submit"
            disabled={{this.busy}}
          >Create team</button>
        </div>
      </form>
    </div>
  </template>
}
