import { pageTitle } from 'ember-page-title';
import AuthLayout from '../components/auth-layout';
import LoginForm from '../components/login-form';

<template>
  {{pageTitle "Sign in"}}
  <AuthLayout
    @title="Sign in"
    @subtitle="Welcome back. Sign in to your workspace."
  >
    <LoginForm />
  </AuthLayout>
</template>
