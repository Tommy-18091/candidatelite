import { pageTitle } from 'ember-page-title';
import CandidateForm from '../../../components/candidate-form';

<template>
  {{pageTitle "Add candidate"}}
  <section class="page">
    <h1 class="page__title">Add candidate</h1>
    <p class="muted">Add candidates one at a time. After saving, the form is
      ready for the next one.</p>
    <CandidateForm />
  </section>
</template>
