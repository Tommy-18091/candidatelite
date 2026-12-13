import Component from '@glimmer/component';
import { tracked } from '@glimmer/tracking';
import { service } from '@ember/service';
import { on } from '@ember/modifier';
import { fn } from '@ember/helper';
import FormField from './form-field';
import TeamCheckboxes from './team-checkboxes';
import NewTeamInline from './new-team-inline';
import { eq } from 'candidatelite-ui/utils/format';

const USERNAME = /^[A-Za-z0-9._-]{3,50}$/;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

function toggled(list, id) {
  return list.includes(id) ? list.filter((x) => x !== id) : [...list, id];
}

/**
 * HR: list recruiters with their teams, add a recruiter with a temporary password and teams
 * (D-102), and change a recruiter's teams.
 */
export default class RecruitersSettings extends Component {
  @service api;

  @tracked members = [];
  @tracked teams = [];
  @tracked loading = true;
  @tracked error = null;
  @tracked notice = null;

  // add form
  @tracked fullName = '';
  @tracked username = '';
  @tracked email = '';
  @tracked temporaryPassword = '';
  @tracked teamIds = [];
  @tracked fieldErrors = {};
  @tracked busy = false;

  // edit teams
  @tracked editingId = null;
  @tracked editTeamIds = [];

  constructor(owner, args) {
    super(owner, args);
    this.load();
  }

  async load() {
    try {
      [this.members, this.teams] = await Promise.all([
        this.api.get('/api/org/members'),
        this.api.get('/api/teams'),
      ]);
    } catch (e) {
      this.error = e.message;
    } finally {
      this.loading = false;
    }
  }

  update = (field) => (event) => {
    this[field] = event.target.value;
  };

  toggleTeam = (id) => (this.teamIds = toggled(this.teamIds, id));
  toggleEditTeam = (id) => (this.editTeamIds = toggled(this.editTeamIds, id));

  teamCreated = (team) => {
    this.teams = [...this.teams, team].sort((a, b) =>
      a.name.localeCompare(b.name),
    );
    this.teamIds = [...this.teamIds, team.id];
  };

  add = async (event) => {
    event.preventDefault();
    this.error = null;
    this.notice = null;
    const e = {};
    if (!this.fullName.trim()) e.fullName = 'Required';
    if (!USERNAME.test(this.username.trim()))
      e.username = "Use 3-50 letters, digits, '.', '_' or '-'";
    if (!EMAIL.test(this.email.trim())) e.email = 'Enter a valid email address';
    if (this.temporaryPassword.length < 8)
      e.temporaryPassword = 'Must be at least 8 characters';
    if (!this.teamIds.length) e.teamIds = 'Choose at least one team';
    this.fieldErrors = e;
    if (Object.keys(e).length) return;

    this.busy = true;
    try {
      const created = await this.api.post('/api/org/members', {
        fullName: this.fullName.trim(),
        username: this.username.trim(),
        email: this.email.trim(),
        temporaryPassword: this.temporaryPassword,
        teamIds: this.teamIds,
      });
      this.notice = `${created.fullName} can now sign in with ${created.email} and the temporary password. They will be asked to change it.`;
      this.fullName = this.username = this.email = this.temporaryPassword = '';
      this.teamIds = [];
      await this.load();
    } catch (err) {
      this.fieldErrors = err.fields ?? {};
      this.error = Object.keys(this.fieldErrors).length ? null : err.message;
    } finally {
      this.busy = false;
    }
  };

  startEdit = (member) => {
    this.editingId = member.userId;
    this.editTeamIds = member.teams.map((t) => t.id);
    this.error = null;
  };

  cancelEdit = () => (this.editingId = null);

  saveTeams = async () => {
    if (!this.editTeamIds.length) {
      this.error = 'A recruiter needs at least one team.';
      return;
    }
    try {
      await this.api.put(`/api/org/members/${this.editingId}/teams`, {
        teamIds: this.editTeamIds,
      });
      this.editingId = null;
      await this.load();
    } catch (e) {
      this.error = e.message;
    }
  };

  <template>
    <div class="split">
      <div class="card">
        <h2 class="card__title">People</h2>
        {{#if this.error}}<div
            class="alert alert--error"
            role="alert"
          >{{this.error}}</div>{{/if}}
        {{#if this.loading}}
          <p class="muted">Loading…</p>
        {{else}}
          <table class="table">
            <thead><tr><th>Name</th><th>Email</th><th>Teams</th><th
                ></th></tr></thead>
            <tbody>
              {{#each this.members as |m|}}
                <tr>
                  <td>
                    <div class="strong">{{m.fullName}}</div>
                    <div class="muted small">{{m.username}}
                      ·
                      {{if (eq m.role "ADMIN") "HR" "Recruiter"}}</div>
                    {{#if m.mustChangePassword}}<span
                        class="pill pill--warn"
                      >Temporary password</span>{{/if}}
                  </td>
                  <td>{{m.email}}</td>
                  <td>
                    {{#if (eq this.editingId m.userId)}}
                      <TeamCheckboxes
                        @teams={{this.teams}}
                        @selected={{this.editTeamIds}}
                        @onToggle={{this.toggleEditTeam}}
                      />
                    {{else}}
                      {{#each m.teams as |t|}}<span
                          class="chip"
                        >{{t.name}}</span>{{else}}<span class="muted">{{if
                            (eq m.role "ADMIN")
                            "All teams"
                            "None"
                          }}</span>{{/each}}
                    {{/if}}
                  </td>
                  <td class="table__actions">
                    {{#if (eq m.role "RECRUITER")}}
                      {{#if (eq this.editingId m.userId)}}
                        <button
                          class="btn btn--primary btn--small"
                          type="button"
                          {{on "click" this.saveTeams}}
                        >Save</button>
                        <button
                          class="btn btn--ghost btn--small"
                          type="button"
                          {{on "click" this.cancelEdit}}
                        >Cancel</button>
                      {{else}}
                        <button
                          class="btn btn--ghost btn--small"
                          type="button"
                          {{on "click" (fn this.startEdit m)}}
                        >Edit teams</button>
                      {{/if}}
                    {{/if}}
                  </td>
                </tr>
              {{/each}}
            </tbody>
          </table>
        {{/if}}
      </div>

      <form class="card form" novalidate {{on "submit" this.add}}>
        <h2 class="card__title">Add recruiter</h2>
        {{#if this.notice}}<div
            class="alert alert--success"
            role="status"
          >{{this.notice}}</div>{{/if}}
        <FormField
          @id="rec-name"
          @label="Full name"
          @value={{this.fullName}}
          @onInput={{this.update "fullName"}}
          @error={{this.fieldErrors.fullName}}
        />
        <FormField
          @id="rec-username"
          @label="Username"
          @value={{this.username}}
          @onInput={{this.update "username"}}
          @error={{this.fieldErrors.username}}
        />
        <FormField
          @id="rec-email"
          @label="Email"
          @type="email"
          @value={{this.email}}
          @onInput={{this.update "email"}}
          @error={{this.fieldErrors.email}}
        />
        <FormField
          @id="rec-password"
          @label="Temporary password"
          @type="password"
          @value={{this.temporaryPassword}}
          @onInput={{this.update "temporaryPassword"}}
          @error={{this.fieldErrors.temporaryPassword}}
          @autocomplete="new-password"
          @hint="At least 8 characters. They must change it at first sign-in."
        />
        <fieldset
          class="field {{if this.fieldErrors.teamIds 'field--invalid'}}"
        >
          <legend class="field__label">Teams</legend>
          <TeamCheckboxes
            @teams={{this.teams}}
            @selected={{this.teamIds}}
            @onToggle={{this.toggleTeam}}
          />
          <NewTeamInline @onCreated={{this.teamCreated}} />
          {{#if this.fieldErrors.teamIds}}<p
              class="field__error"
              role="alert"
            >{{this.fieldErrors.teamIds}}</p>{{/if}}
        </fieldset>
        <div class="form__actions">
          <button class="btn btn--primary" type="submit" disabled={{this.busy}}>
            {{if this.busy "Adding…" "Add recruiter"}}
          </button>
        </div>
      </form>
    </div>
  </template>
}
