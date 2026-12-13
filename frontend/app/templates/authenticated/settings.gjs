import Component from '@glimmer/component';
import { service } from '@ember/service';
import { pageTitle } from 'ember-page-title';
import { LinkTo } from '@ember/routing';

/** Settings tabs: HR sees Recruiters, Teams, Jobs and Password; a recruiter only Password. */
class SettingsLayout extends Component {
  @service session;

  <template>
    <section class="page page--wide">
      <h1 class="page__title">Settings</h1>
      <nav class="tabs" aria-label="Settings">
        {{#if this.session.isHr}}
          <LinkTo
            @route="authenticated.settings.recruiters"
            class="tabs__tab"
          >Recruiters</LinkTo>
          <LinkTo
            @route="authenticated.settings.teams"
            class="tabs__tab"
          >Teams</LinkTo>
          <LinkTo
            @route="authenticated.settings.jobs"
            class="tabs__tab"
          >Jobs</LinkTo>
        {{/if}}
        <LinkTo
          @route="authenticated.settings.password"
          class="tabs__tab"
        >Password</LinkTo>
      </nav>
      {{yield}}
    </section>
  </template>
}

<template>
  {{pageTitle "Settings"}}
  <SettingsLayout>{{outlet}}</SettingsLayout>
</template>
