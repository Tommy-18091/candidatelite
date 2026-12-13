# CandidateLite UI (Ember)

The browser app for CandidateLite: HR sign-up and login, recruiter management, candidate entry,
search and review. It talks only to the Java API under `/api` (see the main `README.md`).

- Ember 7.4 with Vite and strict GJS templates (`.gjs`), no ember-data.
- Node 22 via nvm: `source ~/.nvm/nvm.sh && nvm use 22`.

| Command         | What it does                                                                               |
| --------------- | ------------------------------------------------------------------------------------------ |
| `npm install`   | install dependencies                                                                       |
| `npm start`     | dev server on http://localhost:4200, `/api` proxied to Tomcat on :8443 (`vite.config.mjs`) |
| `npm run build` | production build into `dist/` (packed into the WAR by `../scripts/deploy.sh`)              |
| `npm run lint`  | JS, template, CSS and formatting checks                                                    |

Where things are: `app/router.js` (pages), `app/routes/` (guards and redirects),
`app/templates/` (pages), `app/components/` (forms and lists), `app/services/api.js`
(every HTTP call), `app/services/session.js` (who is signed in), `app/utils/` (role rules and
display helpers). The learning guide is `../documentation/hibernate-ember-guide.md`.
