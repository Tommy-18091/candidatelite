import { pageTitle } from 'ember-page-title';

/** Left empty on purpose until the core is done (D-112). */
<template>
  {{pageTitle "Dashboard"}}
  <section class="page">
    <h1 class="page__title">Dashboard</h1>
    <div class="card empty">
      <p class="empty__title">Nothing here yet</p>
      <p class="muted">Charts and counts come in a later step. Use
        <strong>Candidates</strong>
        to view and search candidate information.</p>
    </div>
  </section>
</template>
