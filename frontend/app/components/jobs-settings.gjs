import Component from '@glimmer/component';
import { tracked } from '@glimmer/tracking';
import { service } from '@ember/service';
import { on } from '@ember/modifier';
import { fn } from '@ember/helper';
import FormField from './form-field';
import { eq } from 'candidatelite-ui/utils/format';

/** HR: list jobs, open/close them (only HR may, D-108), and create jobs. */
export default class JobsSettings extends Component {
  @service api;

  @tracked jobs = [];
  @tracked teams = [];
  @tracked loading = true;
  @tracked title = '';
  @tracked teamId = '';
  @tracked fieldErrors = {};
  @tracked error = null;
  @tracked busy = false;

  constructor(owner, args) {
    super(owner, args);
    this.load();
  }

  async load() {
    try {
      [this.jobs, this.teams] = await Promise.all([
        this.api.get('/api/jobs'),
        this.api.get('/api/teams'),
      ]);
    } catch (e) {
      this.error = e.message;
    } finally {
      this.loading = false;
    }
  }

  setTitle = (e) => (this.title = e.target.value);
  setTeam = (e) => (this.teamId = e.target.value);

  toggle = async (job) => {
    this.error = null;
    try {
      await this.api.put(`/api/jobs/${job.id}/status`, {
        status: job.status === 'OPEN' ? 'CLOSED' : 'OPEN',
      });
      await this.load();
    } catch (e) {
      this.error = e.message;
    }
  };

  create = async (event) => {
    event.preventDefault();
    this.error = null;
    const errors = {};
    if (this.title.trim().length < 2)
      errors.title = 'Use at least 2 characters';
    if (!this.teamId) errors.teamId = 'Choose a team';
    this.fieldErrors = errors;
    if (Object.keys(errors).length) return;
    this.busy = true;
    try {
      await this.api.post('/api/jobs', {
        title: this.title.trim(),
        teamId: this.teamId,
      });
      this.title = '';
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
        <h2 class="card__title">Jobs</h2>
        {{#if this.error}}<div
            class="alert alert--error"
            role="alert"
          >{{this.error}}</div>{{/if}}
        {{#if this.loading}}
          <p class="muted">Loading…</p>
        {{else}}
          <table class="table">
            <thead><tr><th>Title</th><th>Team</th><th>Status</th><th
                ></th></tr></thead>
            <tbody>
              {{#each this.jobs as |j|}}
                <tr>
                  <td>{{j.title}}</td>
                  <td>{{j.teamName}}</td>
                  <td><span
                      class="pill pill--{{if (eq j.status 'OPEN') 'ok' 'off'}}"
                    >{{if (eq j.status "OPEN") "Open" "Closed"}}</span></td>
                  <td class="table__actions">
                    <button
                      class="btn btn--ghost btn--small"
                      type="button"
                      {{on "click" (fn this.toggle j)}}
                    >{{if (eq j.status "OPEN") "Close" "Reopen"}}</button>
                  </td>
                </tr>
              {{else}}
                <tr><td colspan="4" class="muted">No jobs yet.</td></tr>
              {{/each}}
            </tbody>
          </table>
        {{/if}}
      </div>
      <form class="card form" novalidate {{on "submit" this.create}}>
        <h2 class="card__title">New job</h2>
        <FormField
          @id="job-title"
          @label="Job title"
          @value={{this.title}}
          @onInput={{this.setTitle}}
          @error={{this.fieldErrors.title}}
        />
        <div class="field {{if this.fieldErrors.teamId 'field--invalid'}}">
          <label class="field__label" for="job-team">Team</label>
          <select
            id="job-team"
            class="field__input"
            {{on "change" this.setTeam}}
          >
            <option value="" selected={{eq this.teamId ""}}>Choose a team</option>
            {{#each this.teams as |t|}}
              <option
                value={{t.id}}
                selected={{eq this.teamId t.id}}
              >{{t.name}}</option>
            {{/each}}
          </select>
          {{#if this.fieldErrors.teamId}}<p
              class="field__error"
              role="alert"
            >{{this.fieldErrors.teamId}}</p>{{/if}}
        </div>
        <div class="form__actions">
          <button
            class="btn btn--primary"
            type="submit"
            disabled={{this.busy}}
          >Create job</button>
        </div>
      </form>
    </div>
  </template>
}
