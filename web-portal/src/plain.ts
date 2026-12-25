import type { Role } from './auth';
import { words } from './format';

// The system speaks in codes. This file says the same things the way a colleague would.

export const ROLES: Record<Role, { name: string; does: string }> = {
  EMPLOYEE: { name: 'Employee', does: 'Sign in and ask for access.' },
  TELLER: { name: 'Teller', does: 'Look up customers of your branch and send money for them.' },
  LOAN_OFFICER: { name: 'Loan officer', does: 'Look up customers of your branch and prepare loans.' },
  LOAN_APPROVER: { name: 'Loan approver', does: 'Approve loans that a loan officer prepared.' },
  BRANCH_MANAGER: { name: 'Branch manager', does: 'Approve large transfers and role requests of your branch.' },
  SECURITY_ANALYST: { name: 'Security analyst', does: 'Watch for unusual behaviour, and decide what happens next.' },
  AUDITOR: { name: 'Auditor', does: 'Read the activity log and check that the rules are followed.' },
  ADMIN: { name: 'Administrator', does: 'Decide who gets access, and keep the system running.' },
};
export const roleName = (role: string) => ROLES[role as Role]?.name ?? words(role);
/** The services write "TELLER" in their texts. People read "Teller". */
export const withRoleNames = (text: string) => text.replace(/\b[A-Z][A-Z_]+[A-Z]\b/g, word => ROLES[word as Role]?.name ?? word);

/** Pairs one person must not have together. Only for a hint: the server decides. */
const BANKING = ['TELLER', 'LOAN_OFFICER', 'LOAN_APPROVER', 'BRANCH_MANAGER'];
const CONFLICTS: Record<string, string[]> = {
  LOAN_OFFICER: ['LOAN_APPROVER'],
  TELLER: ['BRANCH_MANAGER'],
  AUDITOR: [...BANKING, 'SECURITY_ANALYST', 'ADMIN'],
  SECURITY_ANALYST: BANKING,
  ADMIN: BANKING,
};
export const conflictsWith = (role: string, held: readonly string[]) =>
  held.filter(other => CONFLICTS[role]?.includes(other) || CONFLICTS[other]?.includes(role));

/** Finishes the sentence "ravi.teller ...". Groups are only for the list in the filter. */
export const ACTIONS: Record<string, { did: string; group: string }> = {
  LIST_CUSTOMERS: { did: 'opened the customer list', group: 'Customers' },
  VIEW_CUSTOMER: { did: 'opened a customer', group: 'Customers' },
  SEARCH_CUSTOMER: { did: 'looked up a customer by PAN', group: 'Customers' },
  REVEAL_PII: { did: 'uncovered private details of a customer', group: 'Customers' },
  VIEW_ACCOUNT: { did: 'opened an account', group: 'Customers' },
  TRANSFER_COMPLETED: { did: 'sent money', group: 'Money' },
  TRANSFER_PENDING_APPROVAL: { did: 'started a large transfer', group: 'Money' },
  TRANSFER_APPROVED: { did: 'approved a transfer', group: 'Money' },
  TRANSFER_REJECTED: { did: 'rejected a transfer', group: 'Money' },
  ACCESS_DENIED: { did: 'tried to open something and was refused', group: 'Refused' },
  SEPARATION_OF_DUTIES_VIOLATION: { did: 'tried to approve their own work', group: 'Refused' },
  RATE_LIMITED: { did: 'sent too many requests', group: 'Refused' },
  BLOCKED_USER_REQUEST: { did: 'tried to work while blocked', group: 'Refused' },
  ACCESS_REQUESTED: { did: 'asked for a role', group: 'Roles' },
  ACCESS_APPROVED: { did: 'approved a role request', group: 'Roles' },
  ACCESS_REJECTED: { did: 'rejected a role request', group: 'Roles' },
  ACCESS_REFUSED_SEPARATION_OF_DUTIES: { did: 'asked for a role that conflicts with another', group: 'Roles' },
  ROLE_GRANTED: { did: 'gave a role to', group: 'Roles' },
  ROLE_REVOKED: { did: 'removed a role from', group: 'Roles' },
  ROLE_CHANGE_FAILED: { did: "couldn't change a role", group: 'Roles' },
  ACCESS_REVIEW_STARTED: { did: 'started an access review', group: 'Roles' },
  ACCESS_REVIEWED: { did: 'reviewed a role of', group: 'Roles' },
  USER_BLOCKED: { did: 'blocked', group: 'Security' },
  USER_UNBLOCKED: { did: 'unblocked', group: 'Security' },
  INCIDENT_RESOLVED: { did: 'closed incident', group: 'Security' },
  LIVE_ALERTS_OPENED: { did: 'connected to the live alerts', group: 'Security' },
  SEARCH_AUDIT_LOG: { did: 'searched this log', group: 'Checks' },
  VIEW_AUDIT_ENTRY: { did: 'opened a log entry', group: 'Checks' },
  VERIFY_AUDIT_CHAIN: { did: 'checked this log for tampering', group: 'Checks' },
  COMPLIANCE_CHECK_RUN: { did: 'ran the compliance check', group: 'Checks' },
  COMPLIANCE_VIOLATION: { did: 'found a broken rule for', group: 'Checks' },
  COMPLIANCE_VIOLATION_RESOLVED: { did: 'saw that a problem is solved for', group: 'Checks' },
  COMPLIANCE_REPORT_DOWNLOADED: { did: 'downloaded a compliance report', group: 'Checks' },
  AI_LOG_SEARCH: { did: 'asked the assistant about this log', group: 'Assistant' },
  AI_INCIDENT_SUMMARY: { did: 'read the AI summary of incident', group: 'Assistant' },
  AI_RISK_EXPLANATION: { did: 'asked the AI to explain the score of', group: 'Assistant' },
};
/** An action nobody described yet still gets a readable sentence. */
export const didWhat = (action: string) => ACTIONS[action]?.did ?? `did "${words(action)}"`;

/** What an analyst should do with each kind of evidence. */
export const CHECKS: Record<string, string> = {
  BULK_ACCESS: 'Was there a task that needs this many customers, such as a mailing?',
  MASS_DOWNLOAD: 'Was a large export agreed with their manager?',
  ODD_HOURS: 'Did they work late with permission?',
  VIP_SNOOPING: 'Did these VIP customers ask for anything today?',
  ACCESS_PROBING: 'Did they get lost, or are they testing what they can reach?',
  PII_REVEAL_SPIKE: 'Do the reasons they typed match real customer visits?',
  SEPARATION_OF_DUTIES: 'Do they know that nobody may approve their own work?',
  RATE_LIMITED: 'Is a program using their account?',
  NEW_IP_ADDRESS: 'Did they change their desk, branch or computer?',
  UNUSUAL_VOLUME: 'Was today busier than normal at the branch?',
};

export const RULES: Record<string, { name: string; why: string; fix: string }> = {
  SEPARATION_OF_DUTIES: {
    name: 'Two roles that must stay apart',
    why: 'With both roles, one person could commit fraud alone and nobody would notice.',
    fix: 'Remove one of the two roles in an access review.',
  },
  ROLE_WITHOUT_APPROVAL: {
    name: 'A role nobody approved',
    why: 'The role was given directly in Keycloak, not through a request that someone approved.',
    fix: 'Remove it in Keycloak. If the person needs it, they ask for it under My access.',
  },
  EXCESS_ACCESS: {
    name: 'More roles than one job needs',
    why: 'Every extra role is one more thing that can be misused.',
    fix: "Ask their manager which roles they use, and remove the others in an access review.",
  },
  INACTIVE_USER: {
    name: 'An unused account',
    why: 'Someone else could use the account, and nobody would notice.',
    fix: 'Disable the account in Keycloak.',
  },
};

/** 50 opens an incident, above 80 blocks. The same limits as in the threat detection service. */
export function riskLevel(score: number) {
  return score > 80 ? { tone: 'bad', name: 'Very high', says: 'Access is blocked automatically at this level.' } as const
    : score >= 50 ? { tone: 'warn', name: 'High', says: 'A person must look at this. An incident is open.' } as const
    : score > 0 ? { tone: 'calm', name: 'Low', says: 'Something small was unusual. No action is needed.' } as const
    : { tone: 'calm', name: 'None', says: 'Nothing unusual is counted right now.' } as const;
}

export const GLOSSARY: { word: string; means: string; for?: Role[] }[] = [
  { word: 'Recorded', means: 'The system writes down who did what and when. You can work normally: it only stands out if something is unusual.' },
  { word: 'Role', means: 'What your job allows you to do here. You can have more than one.' },
  { word: 'Four-eyes rule', means: 'Important things need two people: one who starts them and another who approves them.' },
  { word: 'Masked', means: 'Part of a private number is hidden, such as XXXX-XXXX-5634.', for: ['TELLER', 'LOAN_OFFICER', 'BRANCH_MANAGER'] },
  { word: 'PAN', means: 'The tax number of a customer: 5 letters, 4 digits, 1 letter.', for: ['TELLER', 'LOAN_OFFICER', 'BRANCH_MANAGER'] },
  { word: 'VIP', means: 'A well-known customer. Looking at several of them without a reason stands out.', for: ['TELLER', 'LOAN_OFFICER', 'BRANCH_MANAGER', 'SECURITY_ANALYST', 'ADMIN'] },
  { word: 'Risk score', means: 'A number from 0 to 100 that grows when somebody does unusual things. It halves every 4 hours.', for: ['SECURITY_ANALYST', 'ADMIN'] },
  { word: 'Incident', means: 'A case that opens by itself when a risk score reaches 50. A person has to decide it.', for: ['SECURITY_ANALYST', 'ADMIN', 'AUDITOR'] },
  { word: 'False alarm', means: 'It looked suspicious, but there was a good reason. The employee can work again.', for: ['SECURITY_ANALYST', 'ADMIN'] },
  { word: 'Tampering', means: 'Changing or deleting log entries afterwards. Every entry is locked to the one before, so this always shows.', for: ['AUDITOR', 'ADMIN', 'SECURITY_ANALYST'] },
  { word: 'Checkpoint', means: 'A short text that proves how the log looked on one day. Keep it outside the bank\'s systems.', for: ['AUDITOR', 'ADMIN'] },
  { word: 'Access review', means: 'Once a quarter, somebody confirms that every person still needs their roles.', for: ['BRANCH_MANAGER', 'ADMIN', 'AUDITOR'] },
];
