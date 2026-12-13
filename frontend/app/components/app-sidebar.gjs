import Component from '@glimmer/component';
import { service } from '@ember/service';
import { LinkTo } from '@ember/routing';

/** Side tabs (D-113). HR: Dashboard, Candidates, Settings. Recruiter: New candidate, My candidates, Settings. */
export default class AppSidebar extends Component {
  @service session;

  <template>
    <nav class="sidebar" aria-label="Main">
      {{#if this.session.isHr}}
        <LinkTo
          @route="authenticated.dashboard"
          class="sidebar__link"
        >Dashboard</LinkTo>
        <LinkTo
          @route="authenticated.candidates.index"
          class="sidebar__link"
        >Candidates</LinkTo>
        <LinkTo
          @route="authenticated.candidates.new"
          class="sidebar__link sidebar__link--sub"
        >Add candidate</LinkTo>
      {{else}}
        <LinkTo @route="authenticated.candidates.new" class="sidebar__link">New
          candidate</LinkTo>
        <LinkTo @route="authenticated.candidates.index" class="sidebar__link">My
          candidates</LinkTo>
      {{/if}}
      <LinkTo
        @route="authenticated.settings"
        class="sidebar__link"
      >Settings</LinkTo>
    </nav>
  </template>
}
