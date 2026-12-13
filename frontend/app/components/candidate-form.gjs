import Component from '@glimmer/component';
import { tracked } from '@glimmer/tracking';
import { service } from '@ember/service';
import { on } from '@ember/modifier';
import { fn } from '@ember/helper';
import FormField from './form-field';
import NewTeamInline from './new-team-inline';
import { eq, includes } from 'candidatelite-ui/utils/format';

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

/**
 * Create or edit one candidate (D-109). Args: @candidate (detail, edit mode) and @onSaved(detail).
 * The team list and job list come from the server, already limited to what the user may use:
 * a recruiter sees only their own teams. HR can add a new team or job without leaving the form;
 * recruiters only create candidates (D-114).
 */
export default class CandidateForm extends Component {
  @service api;
  @service session;

  @tracked firstName = '';
  @tracked lastName = '';
  @tracked email = '';
  @tracked phone = '';
  @tracked yearsOfExperience = '';
  @tracked skills = '';
  @tracked currentCompany = '';
  @tracked location = '';
  @tracked notes = '';
  @tracked teamId = '';
  @tracked jobIds = [];

  @tracked teams = [];
  @tracked openJobs = [];
  @tracked newJobTitle = '';
  @tracked addingJob = false;
  @tracked jobError = null;

  @tracked fieldErrors = {};
  @tracked error = null;
  @tracked notice = null;
  @tracked busy = false;

  constructor(owner, args) {
    super(owner, args);
    const c = args.candidate;
    if (c) {
      this.firstName = c.firstName;
      this.lastName = c.lastName;
      this.email = c.email;
      this.phone = c.phone ?? '';
      this.yearsOfExperience = String(c.yearsOfExperience);
      this.skills = c.skills.join(', ');
      this.currentCompany = c.currentCompany ?? '';
      this.location = c.location ?? '';
      this.notes = c.notes ?? '';
      this.teamId = c.teamId;
      this.jobIds = c.applications.map((a) => a.jobId);
    }
    this.loadOptions();
  }

  get isEdit() {
    return Boolean(this.args.candidate);
  }

  async loadOptions() {
    try {
      const [teams, jobs] = await Promise.all([
        this.api.get('/api/teams'),
        this.api.get('/api/jobs?status=OPEN'),
      ]);
      this.teams = teams;
      this.openJobs = jobs;
      if (!this.teamId && teams.length === 1) this.teamId = teams[0].id;
    } catch (e) {
      this.error = e.message;
    }
  }

  /** Open jobs of the chosen team, plus jobs this candidate is already linked to. */
  get jobChoices() {
    const linked = (this.args.candidate?.applications ?? []).map((a) => ({
      id: a.jobId,
      title: a.jobTitle,
      closed: a.jobStatus === 'CLOSED',
    }));
    const linkedIds = new Set(linked.map((j) => j.id));
    const open = this.openJobs
      .filter((j) => j.teamId === this.teamId && !linkedIds.has(j.id))
      .map((j) => ({ id: j.id, title: j.title, closed: false }));
    return [...linked, ...open];
  }

  // Only jobs shown for the chosen team count: a job ticked before switching team is dropped.
  get selectedJobIds() {
    const shown = new Set(this.jobChoices.map((j) => j.id));
    return this.jobIds.filter((id) => shown.has(id));
  }

  update = (field) => (event) => {
    this[field] = event.target.value;
  };

  toggleJob = (id) => {
    this.jobIds = this.jobIds.includes(id)
      ? this.jobIds.filter((x) => x !== id)
      : [...this.jobIds, id];
  };

  teamCreated = (team) => {
    this.teams = [...this.teams, team].sort((a, b) =>
      a.name.localeCompare(b.name),
    );
    this.teamId = team.id;
  };

  toggleAddJob = () => {
    this.addingJob = !this.addingJob;
    this.jobError = null;
  };

  addJob = async () => {
    if (!this.teamId) {
      this.jobError = 'Choose a team first';
      return;
    }
    if (this.newJobTitle.trim().length < 2) {
      this.jobError = 'Use at least 2 characters';
      return;
    }
    try {
      const job = await this.api.post('/api/jobs', {
        title: this.newJobTitle.trim(),
        teamId: this.teamId,
      });
      this.openJobs = [...this.openJobs, job];
      this.jobIds = [...this.jobIds, job.id];
      this.newJobTitle = '';
      this.addingJob = false;
      this.jobError = null;
    } catch (e) {
      this.jobError = e.fields?.title ?? e.fields?.teamId ?? e.message;
    }
  };

  validate() {
    const e = {};
    if (!this.firstName.trim()) e.firstName = 'Required';
    if (!this.lastName.trim()) e.lastName = 'Required';
    if (!EMAIL.test(this.email.trim())) e.email = 'Enter a valid email address';
    const years = Number(this.yearsOfExperience);
    if (
      this.yearsOfExperience === '' ||
      !Number.isInteger(years) ||
      years < 0 ||
      years > 60
    )
      e.yearsOfExperience = 'Enter a whole number from 0 to 60';
    if (!this.teamId) e.teamId = 'Choose a team';
    else if (!this.selectedJobIds.length) e.jobIds = 'Select at least one job';
    return e;
  }

  payload() {
    return {
      firstName: this.firstName.trim(),
      lastName: this.lastName.trim(),
      email: this.email.trim(),
      phone: this.phone.trim() || null,
      yearsOfExperience: Number(this.yearsOfExperience),
      skills: this.skills
        .split(',')
        .map((s) => s.trim())
        .filter(Boolean),
      currentCompany: this.currentCompany.trim() || null,
      location: this.location.trim() || null,
      notes: this.notes.trim() || null,
      teamId: this.teamId,
      jobIds: this.selectedJobIds,
    };
  }

  submit = async (event) => {
    event.preventDefault();
    this.error = null;
    this.notice = null;
    this.fieldErrors = this.validate();
    if (Object.keys(this.fieldErrors).length) return;

    this.busy = true;
    try {
      if (this.isEdit) {
        const saved = await this.api.put(
          `/api/candidates/${this.args.candidate.id}`,
          this.payload(),
        );
        this.notice = 'Saved.';
        this.args.onSaved?.(saved);
      } else {
        const saved = await this.api.post('/api/candidates', this.payload());
        this.notice = `${saved.firstName} ${saved.lastName} was added. You can add the next candidate.`;
        this.reset();
        this.args.onSaved?.(saved);
      }
    } catch (e) {
      this.fieldErrors = e.fields ?? {};
      this.error = Object.keys(this.fieldErrors).length
        ? 'Please correct the highlighted fields.'
        : e.message;
    } finally {
      this.busy = false;
    }
  };

  /** Ready for the next candidate; the team stays selected. */
  reset() {
    this.firstName = this.lastName = this.email = this.phone = '';
    this.yearsOfExperience = this.skills = this.currentCompany = '';
    this.location = this.notes = '';
    this.jobIds = [];
  }

  <template>
    <form class="form card" novalidate {{on "submit" this.submit}}>
      {{#if this.error}}
        <div class="alert alert--error" role="alert">{{this.error}}</div>
      {{/if}}
      {{#if this.notice}}
        <div class="alert alert--success" role="status">{{this.notice}}</div>
      {{/if}}

      <div class="form__row">
        <FormField
          @id="cand-first"
          @label="First name"
          @value={{this.firstName}}
          @onInput={{this.update "firstName"}}
          @error={{this.fieldErrors.firstName}}
        />
        <FormField
          @id="cand-last"
          @label="Last name"
          @value={{this.lastName}}
          @onInput={{this.update "lastName"}}
          @error={{this.fieldErrors.lastName}}
        />
      </div>
      <div class="form__row">
        <FormField
          @id="cand-email"
          @label="Email"
          @type="email"
          @value={{this.email}}
          @onInput={{this.update "email"}}
          @error={{this.fieldErrors.email}}
        />
        <FormField
          @id="cand-phone"
          @label="Phone (optional)"
          @type="tel"
          @value={{this.phone}}
          @onInput={{this.update "phone"}}
          @error={{this.fieldErrors.phone}}
        />
      </div>
      <div class="form__row">
        <FormField
          @id="cand-years"
          @label="Years of experience"
          @type="number"
          @value={{this.yearsOfExperience}}
          @onInput={{this.update "yearsOfExperience"}}
          @error={{this.fieldErrors.yearsOfExperience}}
        />
        <FormField
          @id="cand-skills"
          @label="Skills"
          @value={{this.skills}}
          @onInput={{this.update "skills"}}
          @error={{this.fieldErrors.skills}}
          @hint="Separate with commas, e.g. Java, SQL, AWS"
        />
      </div>
      <div class="form__row">
        <FormField
          @id="cand-company"
          @label="Current company (optional)"
          @value={{this.currentCompany}}
          @onInput={{this.update "currentCompany"}}
          @error={{this.fieldErrors.currentCompany}}
        />
        <FormField
          @id="cand-location"
          @label="Location (optional)"
          @value={{this.location}}
          @onInput={{this.update "location"}}
          @error={{this.fieldErrors.location}}
        />
      </div>

      <div class="field {{if this.fieldErrors.teamId 'field--invalid'}}">
        <label class="field__label" for="cand-team">Team</label>
        <select
          id="cand-team"
          class="field__input"
          {{on "change" (this.update "teamId")}}
        >
          <option value="" selected={{eq this.teamId ""}}>Choose a team</option>
          {{#each this.teams as |t|}}
            <option
              value={{t.id}}
              selected={{eq this.teamId t.id}}
            >{{t.name}}</option>
          {{/each}}
        </select>
        {{#if this.session.isHr}}
          <NewTeamInline @onCreated={{this.teamCreated}} />
        {{/if}}
        {{#if this.fieldErrors.teamId}}<p
            class="field__error"
            role="alert"
          >{{this.fieldErrors.teamId}}</p>{{/if}}
      </div>

      <fieldset class="field {{if this.fieldErrors.jobIds 'field--invalid'}}">
        <legend class="field__label">Applied for (at least one)</legend>
        <div class="checks">
          {{#each this.jobChoices as |job|}}
            <label class="checks__item">
              <input
                type="checkbox"
                checked={{includes this.jobIds job.id}}
                {{on "change" (fn this.toggleJob job.id)}}
              />
              {{job.title}}
              {{#if job.closed}}<span
                  class="pill pill--off"
                >Closed</span>{{/if}}
            </label>
          {{else}}
            <p class="muted">{{if
                this.teamId
                (if
                  this.session.isHr
                  "No open jobs in this team yet."
                  "No open jobs in this team yet. Ask your HR to add one."
                )
                "Choose a team to see its open jobs."
              }}</p>
          {{/each}}
        </div>
        {{#if this.session.isHr}}
          {{! only HR creates jobs (D-114) }}
          {{#if this.addingJob}}
            <div class="inline-add">
              <input
                class="field__input inline-add__input"
                type="text"
                placeholder="Job title"
                aria-label="New job title"
                value={{this.newJobTitle}}
                {{on "input" (this.update "newJobTitle")}}
              />
              <button
                class="btn btn--primary btn--small"
                type="button"
                {{on "click" this.addJob}}
              >Add job</button>
              <button
                class="btn btn--ghost btn--small"
                type="button"
                {{on "click" this.toggleAddJob}}
              >Cancel</button>
            </div>
          {{else}}
            <button
              class="btn btn--link"
              type="button"
              {{on "click" this.toggleAddJob}}
            >+ New job</button>
          {{/if}}
        {{/if}}
        {{#if this.jobError}}<p
            class="field__error"
            role="alert"
          >{{this.jobError}}</p>{{/if}}
        {{#if this.fieldErrors.jobIds}}<p
            class="field__error"
            role="alert"
          >{{this.fieldErrors.jobIds}}</p>{{/if}}
      </fieldset>

      <div class="field {{if this.fieldErrors.notes 'field--invalid'}}">
        <label class="field__label" for="cand-notes">Notes (optional)</label>
        <textarea
          id="cand-notes"
          class="field__input"
          rows="3"
          value={{this.notes}}
          {{on "input" (this.update "notes")}}
        ></textarea>
        {{#if this.fieldErrors.notes}}<p
            class="field__error"
            role="alert"
          >{{this.fieldErrors.notes}}</p>{{/if}}
      </div>

      <div class="form__actions">
        <button class="btn btn--primary" type="submit" disabled={{this.busy}}>
          {{#if this.busy}}Saving…{{else}}{{if
              this.isEdit
              "Save changes"
              "Add candidate"
            }}{{/if}}
        </button>
      </div>
    </form>
  </template>
}
