import { on } from '@ember/modifier';
import { fn } from '@ember/helper';
import { includes } from 'candidatelite-ui/utils/format';

/** Checkbox list of teams. Args: @teams @selected (ids) @onToggle(id) @idPrefix */
<template>
  <div class="checks">
    {{#each @teams as |team|}}
      <label class="checks__item">
        <input
          type="checkbox"
          checked={{includes @selected team.id}}
          {{on "change" (fn @onToggle team.id)}}
        />
        {{team.name}}
      </label>
    {{else}}
      <p class="muted">No teams yet. Add one below.</p>
    {{/each}}
  </div>
</template>
