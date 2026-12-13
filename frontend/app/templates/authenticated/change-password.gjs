import Component from '@glimmer/component';
import { service } from '@ember/service';
import { pageTitle } from 'ember-page-title';
import ChangePasswordForm from '../../components/change-password-form';
import { homeRouteFor } from 'candidatelite-ui/utils/access';

/** Forced screen after logging in with a temporary password (D-102). */
class ForcedPasswordChange extends Component {
  @service session;
  @service router;

  done = () => this.router.transitionTo(homeRouteFor(this.session.role));

  <template>
    <section class="page page--narrow">
      <h1 class="page__title">Set your password</h1>
      <p class="muted">Your HR created your account with a temporary password.
        Choose your own password to continue.</p>
      <ChangePasswordForm @temporary={{true}} @onChanged={{this.done}} />
    </section>
  </template>
}

<template>
  {{pageTitle "Set your password"}}
  <ForcedPasswordChange />
</template>
