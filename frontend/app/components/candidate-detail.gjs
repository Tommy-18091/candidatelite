import Component from '@glimmer/component';
import { tracked } from '@glimmer/tracking';
import { service } from '@ember/service';
import { on } from '@ember/modifier';
import { fn } from '@ember/helper';
import { LinkTo } from '@ember/routing';
import CandidateForm from './candidate-form';
import {
  APPLICATION_STATUSES,
  eq,
  formatDate,
  statusLabel,
} from 'candidatelite-ui/utils/format';

/**
 * One candidate: edit form for HR and recruiters, application statuses (changed by HR only,
 * D-108) and delete (HR only, D-111). Arg: @id
 */
export default class CandidateDetail extends Component {
  @service api;
  @service session;
  @service router;

  @tracked candidate = null;
  @tracked notFound = false;
  @tracked error = null;

  statuses = APPLICATION_STATUSES;

  constructor(owner, args) {
    super(owner, args);
    this.load();
  }

  async load() {
    try {
      this.candidate = await this.api.get(`/api/candidates/${this.args.id}`);
    } catch (e) {
      if (e.status === 404) this.notFound = true;
      else this.error = e.message;
    }
  }

  saved = (detail) => {
    this.candidate = detail;
  };

  changeStatus = async (jobId, event) => {
    this.error = null;
    try {
      this.candidate = await this.api.put(
        `/api/candidates/${this.candidate.id}/jobs/${jobId}/status`,
        { status: event.target.value },
      );
    } catch (e) {
      this.error = e.message;
    }
  };

  remove = async () => {
    const c = this.candidate;
    if (
      !window.confirm(
        `Delete ${c.firstName} ${c.lastName}? This cannot be undone.`,
      )
    )
      return;
    try {
      await this.api.delete(`/api/candidates/${c.id}`);
      this.router.transitionTo('authenticated.candidates.index');
    } catch (e) {
      this.error = e.message;
    }
  };

  <template>
    {{#if this.notFound}}
      <div class="card empty">
        <p class="empty__title">Candidate not found</p>
        <p class="muted">It may have been deleted, or it belongs to a team you
          are not in.</p>
        <LinkTo
          @route="authenticated.candidates.index"
          class="btn btn--ghost"
        >Back to the list</LinkTo>
      </div>
    {{else if this.candidate}}
      <div class="page__head">
        <div>
          <h1 class="page__title">{{this.candidate.firstName}}
            {{this.candidate.lastName}}</h1>
          <p class="muted small">{{this.candidate.teamName}}
            · added
            {{formatDate this.candidate.createdAt}}
            {{#if this.candidate.createdByName}}by
              {{this.candidate.createdByName}}{{/if}}
            · updated
            {{formatDate this.candidate.updatedAt}}</p>
        </div>
        {{#if this.session.isHr}}
          <button
            class="btn btn--danger"
            type="button"
            {{on "click" this.remove}}
          >Delete candidate</button>
        {{/if}}
      </div>

      {{#if this.error}}<div
          class="alert alert--error"
          role="alert"
        >{{this.error}}</div>{{/if}}

      <div class="card">
        <h2 class="card__title">Applications</h2>
        <table class="table">
          <thead><tr><th>Job</th><th>Status</th><th>Updated</th></tr></thead>
          <tbody>
            {{#each this.candidate.applications as |a|}}
              <tr>
                <td>{{a.jobTitle}}
                  {{#if (eq a.jobStatus "CLOSED")}}<span
                      class="pill pill--off"
                    >Closed</span>{{/if}}</td>
                <td>
                  {{#if this.session.isHr}}
                    <select
                      class="field__input field__input--compact"
                      aria-label="Status for {{a.jobTitle}}"
                      {{on "change" (fn this.changeStatus a.jobId)}}
                    >
                      {{#each this.statuses as |s|}}
                        <option
                          value={{s}}
                          selected={{eq a.status s}}
                        >{{statusLabel s}}</option>
                      {{/each}}
                    </select>
                  {{else}}
                    <span class="pill">{{statusLabel a.status}}</span>
                  {{/if}}
                </td>
                <td class="small">{{formatDate a.updatedAt}}</td>
              </tr>
            {{else}}
              <tr><td colspan="3" class="muted">Not linked to any job. Tick jobs
                  under "Applied for" below.</td></tr>
            {{/each}}
          </tbody>
        </table>
      </div>

      <h2 class="section__title">Details</h2>
      <CandidateForm @candidate={{this.candidate}} @onSaved={{this.saved}} />
    {{else if this.error}}
      <div class="alert alert--error" role="alert">{{this.error}}</div>
    {{else}}
      <p class="muted">Loading…</p>
    {{/if}}
  </template>
}
