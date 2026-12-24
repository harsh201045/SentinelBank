import type { Role } from './auth';

export interface Place { path: string; name: string; roles: readonly Role[] }

const BANKERS: Role[] = ['TELLER', 'LOAN_OFFICER', 'BRANCH_MANAGER'];
export const SECURITY: Role[] = ['SECURITY_ANALYST', 'ADMIN'];
const LOG_READERS: Role[] = ['AUDITOR', 'SECURITY_ANALYST', 'ADMIN'];

/** Who sees what. The same rules as in the gateway, which enforces them. The first match is the home page. */
export const NAVIGATION: { group: string; places: Place[] }[] = [
  {
    group: 'Security',
    places: [
      { path: '/security', name: 'Security desk', roles: SECURITY },
      { path: '/incidents', name: 'Incidents', roles: SECURITY },
      { path: '/alerts', name: 'Live alerts', roles: SECURITY },
    ],
  },
  {
    group: 'Oversight',
    places: [
      { path: '/audit', name: 'Audit log', roles: LOG_READERS },
      { path: '/ask', name: 'Ask the log', roles: LOG_READERS },
      { path: '/compliance', name: 'Compliance', roles: ['AUDITOR', 'ADMIN'] },
    ],
  },
  {
    group: 'Banking',
    places: [
      { path: '/customers', name: 'Customers', roles: BANKERS },
      { path: '/transfers', name: 'Transfers', roles: ['TELLER', 'BRANCH_MANAGER'] },
    ],
  },
  {
    group: 'Access',
    places: [
      { path: '/access', name: 'My access', roles: ['EMPLOYEE'] },
      { path: '/approvals', name: 'Approvals', roles: ['BRANCH_MANAGER', 'ADMIN'] },
      { path: '/reviews', name: 'Access reviews', roles: ['BRANCH_MANAGER', 'ADMIN', 'AUDITOR'] },
    ],
  },
];

export const PLACES = NAVIGATION.flatMap(group => group.places);
