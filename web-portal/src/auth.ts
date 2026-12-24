import Keycloak from 'keycloak-js';
import { useSyncExternalStore } from 'react';

/**
 * Login through Keycloak (Authorization Code + PKCE). The tokens stay in memory: nothing goes into
 * localStorage, where injected code could read it. Reloading the page asks Keycloak again, which
 * remembers the employee, so they don't have to type their password.
 */
const keycloak = new Keycloak({
  url: import.meta.env.VITE_KEYCLOAK_URL || 'http://localhost:8180',
  realm: 'sentinelbank',
  clientId: 'sentinel-web',
});

export type Role =
  | 'EMPLOYEE' | 'TELLER' | 'LOAN_OFFICER' | 'LOAN_APPROVER' | 'BRANCH_MANAGER'
  | 'SECURITY_ANALYST' | 'AUDITOR' | 'ADMIN';

export interface Session {
  username: string;
  name: string;
  roles: Role[];
  branches: string[];
}

let session: Session | null = null;
const listeners = new Set<() => void>();

function readToken() {
  const token = keycloak.tokenParsed;
  session = token
    ? {
        username: token.preferred_username ?? '',
        name: token.name ?? token.preferred_username ?? '',
        roles: (token.realm_access?.roles ?? []) as Role[],
        branches: token.branches ?? [],
      }
    : null;
  listeners.forEach(listener => listener());
}

/** Returns when somebody is logged in. Until then the browser is on Keycloak's login page. */
export async function login() {
  // A new token can contain other roles, e.g. after an approved access request
  keycloak.onAuthRefreshSuccess = readToken;
  await keycloak.init({ onLoad: 'login-required', pkceMethod: 'S256', checkLoginIframe: false });
  readToken();
}

export function logout() {
  void keycloak.logout({ redirectUri: window.location.origin });
}

/** A token that is still valid for at least 30 seconds. */
export async function freshToken(): Promise<string> {
  try {
    await keycloak.updateToken(30);
  } catch {
    if (!keycloak.authenticated) {
      void keycloak.login(); // the session is over
    }
    throw new Error('Your session could not be renewed. Please sign in again.');
  }
  return keycloak.token!;
}

/** Gets a new token now, to pick up a role that was just approved. */
export async function reloadRoles() {
  await keycloak.updateToken(-1);
}

/**
 * Who is logged in. The roles only decide what the portal shows. They protect nothing:
 * the gateway and every service check the token themselves.
 */
export function useSession(): Session {
  return useSyncExternalStore(
    listener => {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    () => session,
  )!;
}

export function hasAny(session: Session, roles: readonly Role[]) {
  return roles.some(role => session.roles.includes(role));
}
