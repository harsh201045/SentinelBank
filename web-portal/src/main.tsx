import '@fontsource-variable/anek-latin/wdth.css';
import '@fontsource/ibm-plex-mono/latin-400.css';
import './styles.css';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { createRoot } from 'react-dom/client';
import { BrowserRouter } from 'react-router';
import { App } from './App';
import { login } from './auth';
import { restoreTheme } from './theme';

/**
 * Nothing is loaded without the employee asking for it. Every look at a customer or at the audit log is
 * recorded, and too many of them raise the employee's risk score. Reloading in the background would
 * make honest people look suspicious.
 */
const queries = new QueryClient({
  defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false, refetchOnReconnect: false } },
});

restoreTheme();
const root = createRoot(document.getElementById('root')!);

login().then(
  () => root.render(
    <QueryClientProvider client={queries}>
      <BrowserRouter>
        <App />
      </BrowserRouter>
    </QueryClientProvider>,
  ),
  () => root.render(
    <main className="notice">
      <h1>Sign-in isn't working</h1>
      <p>The login server didn't answer as expected. Check that Keycloak is running, then try again.</p>
      <button className="primary" onClick={() => window.location.assign('/')}>Try again</button>
    </main>,
  ),
);
