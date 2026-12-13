/** Two-panel layout shared by the login and sign-up pages. */
<template>
  <div class="auth">
    <aside class="auth__brand">
      <div class="brand">
        <span class="brand__mark" aria-hidden="true">CL</span>
        <span class="brand__name">CandidateLite</span>
      </div>
      <div class="auth__pitch">
        <h1>Hire with clarity.</h1>
        <p>One workspace for your HR team and recruiters, with every company's
          data kept in its own isolated workspace.</p>
        <ul class="auth__points">
          <li>Recruiters add candidates for their teams</li>
          <li>HR searches, reviews and decides</li>
          <li>Role-based access with a full audit trail</li>
        </ul>
      </div>
      <p class="auth__foot">© CandidateLite</p>
    </aside>
    <main class="auth__panel">
      <div class="auth__card">
        <h2 class="auth__title">{{@title}}</h2>
        {{#if @subtitle}}<p class="auth__subtitle">{{@subtitle}}</p>{{/if}}
        {{yield}}
      </div>
    </main>
  </div>
</template>
