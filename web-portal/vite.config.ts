import react from '@vitejs/plugin-react';
import { loadEnv } from 'vite';
import { defineConfig } from 'vitest/config';

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '');
  const keycloak = env.VITE_KEYCLOAK_URL || 'http://localhost:8180';

  // The browser only ever talks to this address, which passes /api on to the gateway.
  // So the gateway doesn't have to allow requests from other websites (CORS).
  const proxy = { '/api': { target: env.GATEWAY_URL || 'http://localhost:8080', ws: true } };

  return {
    plugins: [react()],
    // Keycloak and the live alerts only accept this address
    server: { port: 3000, strictPort: true, proxy },
    preview: {
      port: 3000,
      strictPort: true,
      proxy,
      // A real web server in front of the built files must send these too
      headers: {
        'Content-Security-Policy': [
          "default-src 'self'",
          `connect-src 'self' ${keycloak}`,
          "img-src 'self' data:",
          "font-src 'self' data:",
          "object-src 'none'",
          "base-uri 'none'",
          "frame-ancestors 'none'",
        ].join('; '),
        'X-Content-Type-Options': 'nosniff',
        'Referrer-Policy': 'no-referrer',
      },
    },
    test: { environment: 'jsdom', setupFiles: './src/test-setup.ts', css: false },
  };
});
