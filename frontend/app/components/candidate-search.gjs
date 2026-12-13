import Component from '@glimmer/component';
import { tracked } from '@glimmer/tracking';
import { service } from '@ember/service';
import { on } from '@ember/modifier';
import { fn } from '@ember/helper';
import { LinkTo } from '@ember/routing';
import {
  APPLICATION_STATUSES,
  eq,
  formatDate,
  statusLabel,
} from 'candidatelite-ui/utils/format';

const PAGE_SIZE = 20;
const FILTERS = [
  'name',
  'email',
  'phone',
  'skill',
  'minExp',
  'maxExp',
  'location',
  'company',
  'teamId',
  'jobId',
  'status',
];

/**
 * Candidate list with simple search: every filled filter is one more AND condition (D-110).
 * HR sees every candidate and may delete; a recruiter sees their own teams' candidates.
 */
export default class CandidateSearch extends Component {
  @service api;
  @service session;

  @tracked filters = Object.fromEntries(FILTERS.map((f) => [f, '']));
  @tracked result = null;
  @tracked page = 0;
  @tracked teams = [];
  @tracked jobs = [];
  @tracked loading = false;
  @tracked error = null;
  @tracked fieldErrors = {};

  statuses = APPLICATION_STATUSES;

  constructor(owner, args) {
    super(owner, args);
    this.loadOptions();
    this.search();
  }

  async loadOptions() {
    try {
      [this.teams, this.jobs] = await Promise.all([
        this.api.get('/api/teams'),
        this.api.get('/api/jobs'),
      ]);
    } catch {
      // the filters still work without the dropdown options
    }
  }

  get totalPages() {
    return this.result
      ? Math.max(1, Math.ceil(this.result.total / PAGE_SIZE))
      : 1;
  }

  get hasPrevious() {
    return this.page > 0;
  }

  get hasNext() {
    return this.page + 1 < this.totalPages;
  }

  get pageLabel() {
    return `Page ${this.page + 1} of ${this.totalPages}`;
  }

  setFilter = (name) => (event) => {
    this.filters = { ...this.filters, [name]: event.target.value };
  };

  submit = (event) => {
    event.preventDefault();
    this.page = 0;
    this.search();
  };

  clear = () => {
    this.filters = Object.fromEntries(FILTERS.map((f) => [f, '']));
    this.page = 0;
    this.search();
  };

  goTo = (delta) => {
    this.page += delta;
    this.search();
  };

  async search() {
    this.loading = true;
    this.error = null;
    this.fieldErrors = {};
    const query = new URLSearchParams({
      page: String(this.page),
      size: String(PAGE_SIZE),
    });
    for (const [k, v] of Object.entries(this.filters)) {
      if (String(v).trim()) query.set(k, String(v).trim());
    }
    try {
      this.result = await this.api.get(`/api/candidates?${query}`);
    } catch (e) {
      this.fieldErrors = e.fields ?? {};
      this.error = Object.keys(this.fieldErrors).length
        ? 'Some filters are not valid: ' +
          Object.entries(this.fieldErrors)
            .map(([k, v]) => `${k}: ${v}`)
            .join(', ')
        : e.message;
    } finally {
      this.loading = false;
    }
  }

  remove = async (candidate) => {
    const name = `${candidate.firstName} ${candidate.lastName}`;
    if (!window.confirm(`Delete ${name}? This cannot be undone.`)) return;
    try {
      await this.api.delete(`/api/candidates/${candidate.id}`);
      await this.search();
    } catch (e) {
      this.error = e.message;
    }
  };

  <template>
    <form class="card filters" novalidate {{on "submit" this.submit}}>
      <div class="filters__grid">
        <label class="filter">
          <span class="field__label">Name</span>
          <input
            class="field__input"
            type="search"
            value={{this.filters.name}}
            {{on "input" (this.setFilter "name")}}
          />
        </label>
        <label class="filter">
          <span class="field__label">Email</span>
          <input
            class="field__input"
            type="search"
            value={{this.filters.email}}
            {{on "input" (this.setFilter "email")}}
          />
        </label>
        <label class="filter">
          <span class="field__label">Phone</span>
          <input
            class="field__input"
            type="search"
            value={{this.filters.phone}}
            {{on "input" (this.setFilter "phone")}}
          />
        </label>
        <label class="filter">
          <span class="field__label">Skill</span>
          <input
            class="field__input"
            type="search"
            value={{this.filters.skill}}
            {{on "input" (this.setFilter "skill")}}
          />
        </label>
        <label class="filter filter--small">
          <span class="field__label">Min. experience</span>
          <input
            class="field__input"
            type="number"
            min="0"
            max="60"
            value={{this.filters.minExp}}
            {{on "input" (this.setFilter "minExp")}}
          />
        </label>
        <label class="filter filter--small">
          <span class="field__label">Max. experience</span>
          <input
            class="field__input"
            type="number"
            min="0"
            max="60"
            value={{this.filters.maxExp}}
            {{on "input" (this.setFilter "maxExp")}}
          />
        </label>
        <label class="filter">
          <span class="field__label">Location</span>
          <input
            class="field__input"
            type="search"
            value={{this.filters.location}}
            {{on "input" (this.setFilter "location")}}
          />
        </label>
        <label class="filter">
          <span class="field__label">Current company</span>
          <input
            class="field__input"
            type="search"
            value={{this.filters.company}}
            {{on "input" (this.setFilter "company")}}
          />
        </label>
        <label class="filter">
          <span class="field__label">Team</span>
          <select
            class="field__input"
            {{on "change" (this.setFilter "teamId")}}
          >
            <option value="" selected={{eq this.filters.teamId ""}}>Any team</option>
            {{#each this.teams as |t|}}
              <option
                value={{t.id}}
                selected={{eq this.filters.teamId t.id}}
              >{{t.name}}</option>
            {{/each}}
          </select>
        </label>
        <label class="filter">
          <span class="field__label">Job</span>
          <select class="field__input" {{on "change" (this.setFilter "jobId")}}>
            <option value="" selected={{eq this.filters.jobId ""}}>Any job</option>
            {{#each this.jobs as |j|}}
              <option
                value={{j.id}}
                selected={{eq this.filters.jobId j.id}}
              >{{j.title}} ({{j.teamName}})</option>
            {{/each}}
          </select>
        </label>
        <label class="filter">
          <span class="field__label">Application status</span>
          <select
            class="field__input"
            {{on "change" (this.setFilter "status")}}
          >
            <option value="" selected={{eq this.filters.status ""}}>Any status</option>
            {{#each this.statuses as |s|}}
              <option
                value={{s}}
                selected={{eq this.filters.status s}}
              >{{statusLabel s}}</option>
            {{/each}}
          </select>
        </label>
      </div>
      <div class="form__actions">
        <button
          class="btn btn--ghost"
          type="button"
          {{on "click" this.clear}}
        >Clear</button>
        <button class="btn btn--primary" type="submit">Search</button>
      </div>
    </form>

    {{#if this.error}}
      <div class="alert alert--error" role="alert">{{this.error}}</div>
    {{/if}}

    <div class="card">
      <div class="results__head">
        <strong>{{if this.result this.result.total 0}} candidates</strong>
        {{#if this.loading}}<span class="muted">Searching…</span>{{/if}}
      </div>
      <table class="table">
        <thead>
          <tr>
            <th>Name</th><th>Email</th><th>Phone</th><th>Exp.</th><th
            >Skills</th><th>Team</th><th>Added</th><th></th>
          </tr>
        </thead>
        <tbody>
          {{#each this.result.items as |c|}}
            <tr>
              <td>
                <LinkTo
                  @route="authenticated.candidates.candidate"
                  @model={{c.id}}
                  class="strong"
                >{{c.firstName}} {{c.lastName}}</LinkTo>
                {{#if c.currentCompany}}<div
                    class="muted small"
                  >{{c.currentCompany}}{{#if c.location}}
                      ·
                      {{c.location}}{{/if}}</div>{{/if}}
              </td>
              <td>{{c.email}}</td>
              <td>{{c.phone}}</td>
              <td>{{c.yearsOfExperience}}</td>
              <td>{{#each c.skills as |s|}}<span
                    class="chip"
                  >{{s}}</span>{{/each}}</td>
              <td>{{c.teamName}}</td>
              <td class="small">{{formatDate c.createdAt}}<div
                  class="muted"
                >{{c.createdByName}}</div></td>
              <td class="table__actions">
                <LinkTo
                  @route="authenticated.candidates.candidate"
                  @model={{c.id}}
                  class="btn btn--ghost btn--small"
                >Open</LinkTo>
                {{#if this.session.isHr}}
                  <button
                    class="btn btn--danger btn--small"
                    type="button"
                    {{on "click" (fn this.remove c)}}
                  >Delete</button>
                {{/if}}
              </td>
            </tr>
          {{else}}
            <tr><td colspan="8" class="muted">{{if
                  this.loading
                  "Loading…"
                  "No candidates match."
                }}</td></tr>
          {{/each}}
        </tbody>
      </table>
      <div class="pager">
        <button
          class="btn btn--ghost btn--small"
          type="button"
          disabled={{if this.hasPrevious false true}}
          {{on "click" (fn this.goTo -1)}}
        >Previous</button>
        <span class="muted">{{this.pageLabel}}</span>
        <button
          class="btn btn--ghost btn--small"
          type="button"
          disabled={{if this.hasNext false true}}
          {{on "click" (fn this.goTo 1)}}
        >Next</button>
      </div>
    </div>
  </template>
}
