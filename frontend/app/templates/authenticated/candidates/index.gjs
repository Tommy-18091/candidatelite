import Component from '@glimmer/component';
import { service } from '@ember/service';
import { pageTitle } from 'ember-page-title';
import { LinkTo } from '@ember/routing';
import CandidateSearch from '../../../components/candidate-search';

class CandidatesPage extends Component {
  @service session;

  get title() {
    return this.session.isHr ? 'Candidates' : 'My candidates';
  }

  <template>
    {{pageTitle this.title}}
    <section class="page page--wide">
      <div class="page__head">
        <h1 class="page__title">{{this.title}}</h1>
        <LinkTo
          @route="authenticated.candidates.new"
          class="btn btn--primary"
        >Add candidate</LinkTo>
      </div>
      {{#unless this.session.isHr}}
        <p class="muted">Candidates of your teams. Only HR can delete candidates
          or change an application status.</p>
      {{/unless}}
      <CandidateSearch />
    </section>
  </template>
}

<template><CandidatesPage /></template>
