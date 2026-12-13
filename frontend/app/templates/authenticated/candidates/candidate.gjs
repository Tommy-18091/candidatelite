import { pageTitle } from 'ember-page-title';
import CandidateDetail from '../../../components/candidate-detail';

/** One-item list keyed by the id: going from one candidate to another builds a fresh page. */
function byId(id) {
  return [id];
}

<template>
  {{pageTitle "Candidate"}}
  <section class="page">
    {{#each (byId @model.id) as |id|}}
      <CandidateDetail @id={{id}} />
    {{/each}}
  </section>
</template>
