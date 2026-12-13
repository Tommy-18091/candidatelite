import { on } from '@ember/modifier';

/**
 * Labelled input with an inline error message.
 * Args: @id @label @type @value @onInput @error @autocomplete @hint
 */
<template>
  <div class="field {{if @error 'field--invalid'}}">
    <label class="field__label" for={{@id}}>{{@label}}</label>
    <input
      id={{@id}}
      class="field__input"
      type={{if @type @type "text"}}
      value={{@value}}
      autocomplete={{@autocomplete}}
      aria-invalid={{if @error "true" "false"}}
      aria-describedby="{{@id}}-msg"
      {{on "input" @onInput}}
      ...attributes
    />
    {{#if @error}}
      <p class="field__error" id="{{@id}}-msg" role="alert">{{@error}}</p>
    {{else if @hint}}
      <p class="field__hint" id="{{@id}}-msg">{{@hint}}</p>
    {{/if}}
  </div>
</template>
