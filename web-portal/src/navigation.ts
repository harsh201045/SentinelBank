import {
  ArrowLeftRight, Bell, ClipboardCheck, House, KeyRound, ListChecks, MessageCircleQuestionMark, Scale, ScrollText,
  ShieldAlert, Siren, Users, type LucideIcon,
} from 'lucide-react';
import type { Role } from './auth';

export interface Place {
  path: string; name: string; roles: readonly Role[]; icon: LucideIcon;
  /** What somebody wants when they need this page, for the home page and the quick search */
  task: string; explain: string; search?: string;
}

const BANKERS: Role[] = ['TELLER', 'LOAN_OFFICER', 'BRANCH_MANAGER'];
export const SECURITY: Role[] = ['SECURITY_ANALYST', 'ADMIN'];
const LOG_READERS: Role[] = ['AUDITOR', 'SECURITY_ANALYST', 'ADMIN'];

/** Who sees what. The same rules as in the gateway, which enforces them. */
export const NAVIGATION: { group: string; places: Place[] }[] = [
  {
    group: '',
    places: [
      { path: '/', name: 'Home', roles: ['EMPLOYEE'], icon: House, task: 'Go to the start page', explain: 'What is waiting for you today.' },
    ],
  },
  {
    group: 'Banking',
    places: [
      { path: '/customers', name: 'Customers', roles: BANKERS, icon: Users, task: 'Find a customer',
        explain: 'By name or PAN, with accounts and balances.', search: 'account balance pan aadhaar phone' },
      { path: '/transfers', name: 'Transfers', roles: ['TELLER', 'BRANCH_MANAGER'], icon: ArrowLeftRight, task: 'Send money',
        explain: 'From one account to another, in three steps.', search: 'transfer pay payment approve rupees track' },
    ],
  },
  {
    group: 'Security',
    places: [
      { path: '/security', name: 'Security desk', roles: SECURITY, icon: ShieldAlert, task: 'See who needs attention',
        explain: 'Employees with unusual behaviour, highest risk first.', search: 'risk score block unblock threat' },
      { path: '/incidents', name: 'Incidents', roles: SECURITY, icon: Siren, task: 'Decide an incident',
        explain: 'Read the evidence, then say: real threat or false alarm.', search: 'case threat resolve' },
      { path: '/alerts', name: 'Live alerts', roles: SECURITY, icon: Bell, task: 'Watch live alerts',
        explain: 'New warnings appear by themselves.', search: 'notification warning' },
    ],
  },
  {
    group: 'Checks',
    places: [
      { path: '/audit', name: 'Activity log', roles: LOG_READERS, icon: ScrollText, task: 'See who did what',
        explain: 'Every action in the bank, newest first.', search: 'audit history tamper verify' },
      { path: '/ask', name: 'Ask the log', roles: LOG_READERS, icon: MessageCircleQuestionMark, task: 'Ask a question about the log',
        explain: 'Type it like a normal question. The AI searches for you.', search: 'ai assistant chat' },
      { path: '/compliance', name: 'Compliance', roles: ['AUDITOR', 'ADMIN'], icon: Scale, task: 'Check the bank\'s rules',
        explain: 'Broken rules, how to fix them, and the PDF report.', search: 'violation report download pdf' },
    ],
  },
  {
    group: 'Access',
    places: [
      { path: '/approvals', name: 'Role requests', roles: ['BRANCH_MANAGER', 'ADMIN'], icon: ClipboardCheck, task: 'Decide role requests',
        explain: 'Colleagues who ask for a role and wait for you.', search: 'approve reject approvals' },
      { path: '/reviews', name: 'Access reviews', roles: ['BRANCH_MANAGER', 'ADMIN', 'AUDITOR'], icon: ListChecks, task: 'Review who has access',
        explain: 'Once a quarter: does everyone still need their roles?', search: 'quarter keep remove revoke' },
      { path: '/access', name: 'My access', roles: ['EMPLOYEE'], icon: KeyRound, task: 'Ask for a role',
        explain: 'See what you may do, and request what is missing.', search: 'permission rights request' },
    ],
  },
];

export const PLACES = NAVIGATION.flatMap(group => group.places);
