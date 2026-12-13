import { defineConfig } from 'vite';
import { extensions, classicEmberSupport, ember } from '@embroider/vite';
import { babel } from '@rollup/plugin-babel';

// In development the UI runs on Vite and /api is proxied to the bundled Tomcat, so the
// browser sees a single origin (cookies and CSRF work exactly as in production, no CORS).
// Tomcat serves HTTPS only, with a self-signed certificate (hence secure: false below).
const backend = process.env.CANDIDATELITE_BACKEND ?? 'https://localhost:8443';

export default defineConfig({
  plugins: [
    classicEmberSupport(),
    ember(),
    babel({
      babelHelpers: 'runtime',
      extensions,
    }),
  ],
  server: {
    port: 4200,
    proxy: {
      '/api': { target: backend, changeOrigin: false, secure: false },
    },
  },
});
