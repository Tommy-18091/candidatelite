import Component from '@glimmer/component';
import { tracked } from '@glimmer/tracking';
import { service } from '@ember/service';
import { on } from '@ember/modifier';

/**
 * "+ New team" next to a team picker. Creates the team (POST /api/teams) and passes it to
 * @onCreated. Shown to HR only: only HR creates teams (D-114).
 */
export default class NewTeamInline extends Component {
  @service api;

  @tracked open = false;
  @tracked name = '';
  @tracked error = null;
  @tracked busy = false;

  toggle = () => {
    this.open = !this.open;
    this.error = null;
  };

  input = (e) => (this.name = e.target.value);

  keydown = (e) => {
    if (e.key === 'Enter') {
      e.preventDefault();
      this.create();
    }
  };

  create = async () => {
    if (this.name.trim().length < 2) {
      this.error = 'Use at least 2 characters';
      return;
    }
    this.busy = true;
    this.error = null;
    try {
      const team = await this.api.post('/api/teams', {
        name: this.name.trim(),
      });
      this.name = '';
      this.open = false;
      this.args.onCreated(team);
    } catch (e) {
      this.error = e.fields?.name ?? e.message;
    } finally {
      this.busy = false;
    }
  };

  <template>
    {{#if this.open}}
      <div class="inline-add">
        <input
          class="field__input inline-add__input"
          type="text"
          placeholder="Team name"
          aria-label="New team name"
          value={{this.name}}
          {{on "input" this.input}}
          {{on "keydown" this.keydown}}
        />
        <button
          class="btn btn--primary btn--small"
          type="button"
          disabled={{this.busy}}
          {{on "click" this.create}}
        >Add team</button>
        <button
          class="btn btn--ghost btn--small"
          type="button"
          {{on "click" this.toggle}}
        >Cancel</button>
      </div>
      {{#if this.error}}<p
          class="field__error"
          role="alert"
        >{{this.error}}</p>{{/if}}
    {{else}}
      <button class="btn btn--link" type="button" {{on "click" this.toggle}}>+
        New team</button>
    {{/if}}
  </template>
}
