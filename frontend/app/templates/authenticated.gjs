import AppHeader from '../components/app-header';
import AppSidebar from '../components/app-sidebar';

/** No side tabs while a temporary password must be changed (D-102). */
function showSidebar(session) {
  return !session.mustChangePassword;
}

<template>
  <div class="app">
    <AppHeader />
    {{#if (showSidebar @controller.session)}}
      <div class="shell">
        <AppSidebar />
        <main class="shell__main">{{outlet}}</main>
      </div>
    {{else}}
      {{outlet}}
    {{/if}}
  </div>
</template>
