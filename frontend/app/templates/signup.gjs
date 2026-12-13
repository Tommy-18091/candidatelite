import { pageTitle } from 'ember-page-title';
import AuthLayout from '../components/auth-layout';
import SignupForm from '../components/signup-form';

<template>
  {{pageTitle "HR sign-up"}}
  <AuthLayout
    @title="Sign up as HR"
    @subtitle="Create your company's workspace. You can add recruiters after signing in."
  >
    <SignupForm />
  </AuthLayout>
</template>
