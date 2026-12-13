import Component from '@glimmer/component';
import { service } from '@ember/service';
import { on } from '@ember/modifier';

/** Top bar: company, user, role (HR or Recruiter) and log out. */
export default class AppHeader extends Component {
  @service session;

  logout = () => this.session.logout();

  <template>
    <header class="topbar">
      <div class="brand brand--dark">
        <span class="brand__mark" aria-hidden="true">CL</span>
        <span class="brand__name">CandidateLite</span>
        {{#if this.session.activeTenant}}
          <span
            class="topbar__tenant"
          >{{this.session.activeTenant.organizationName}}</span>
        {{/if}}
      </div>
      <div class="topbar__right">
        <span class="topbar__user">{{this.session.user.fullName}}
          {{#if this.session.activeTenant}}<span class="badge">{{roleLabel
                this.session.role
              }}</span>{{/if}}
        </span>
        <button
          class="btn btn--ghost"
          type="button"
          {{on "click" this.logout}}
        >Log out</button>
      </div>
    </header>
  </template>
}

function roleLabel(role) {
  return role === 'ADMIN' ? 'HR' : role === 'RECRUITER' ? 'Recruiter' : role;
}
