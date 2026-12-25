import {
  ArrowLeftRight, ArrowRight, ClipboardCheck, KeyRound, ListChecks, Scale, Siren, X, type LucideIcon,
} from 'lucide-react';
import { useEffect, useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import { useAction, useGet } from '../api';
import { hasAny, reloadRoles, useSession, type Role } from '../auth';
import { day, greeting, longDay, many, money } from '../format';
import { PLACES, SECURITY } from '../navigation';
import { roleName } from '../plain';
import { Rosette } from '../Rosette';
import type { AccessRequest, AccessReview, Incident, Page as PageOf, ReviewItem, Transfer, Violation } from '../types';
import { Fault, Message, Panel } from '../ui';

interface Task { key: string; count: number; icon: LucideIcon; urgent?: boolean; title: string; text: ReactNode; to: string; action: string }

/**
 * What is waiting, and what one can do. It never asks for customers or the activity log: opening those is
 * recorded and scored, and nobody should get a risk score for looking at the start page.
 */
export function HomePage() {
  const session = useSession();
  const { tasks, loading, failed } = useTasks();
  const places = PLACES.filter(place => place.path !== '/' && hasAny(session, place.roles));
  const first = places[0];
  useEffect(() => { document.title = 'Home · SentinelBank'; }, []);
  const waiting = tasks.reduce((sum, task) => sum + task.count, 0);
  const status = loading ? 'Looking for work that is waiting for you…'
    : tasks.length > 0 ? `${many(waiting, 'thing')} ${waiting === 1 ? 'is' : 'are'} waiting for you.`
    : failed.length > 0 ? 'Not everything could be checked.' : 'Nothing is waiting for you.';

  return (
    <>
      <section className="hero">
        <Rosette />
        <div>
          <p>{longDay(new Date())}</p>
          <h1>{greeting()}, {session.name.split(/[ .]/)[0]}</h1>
          <p className="status" aria-live="polite">{status}</p>
          {first && <Link className="button gold" to={first.path}><first.icon aria-hidden />{first.task}</Link>}
        </div>
      </section>
      <Welcome />
      <NewRole />
      {failed.length > 0 && (
        <Message tone="warn"><p>{failed.join(', ')} can't be reached right now, so work may be missing here. Reload the page in a minute.</p></Message>
      )}
      {!loading && tasks.length > 0 && (
        <section>
          <h2 className="section">Waiting for you</h2>
          <ul className="tasks">
            {tasks.map(task => (
              <li key={task.key} className={task.urgent ? 'urgent' : undefined}>
                <task.icon aria-hidden />
                <div><strong>{task.title}</strong><p>{task.text}</p></div>
                <Link className={task.urgent ? 'button primary' : 'button'} to={task.to}>{task.action}<ArrowRight aria-hidden /></Link>
              </li>
            ))}
          </ul>
        </section>
      )}
      <section>
        <h2 className="section">What you can do</h2>
        <ul className="tiles">
          {places.map(place => (
            <li key={place.path}>
              <Link to={place.path}><place.icon aria-hidden /><strong>{place.task}</strong><span>{place.explain}</span></Link>
            </li>
          ))}
        </ul>
      </section>
    </>
  );
}

function useTasks() {
  const session = useSession();
  const manager = hasAny(session, ['BRANCH_MANAGER']);
  const decides = hasAny(session, ['BRANCH_MANAGER', 'ADMIN']);
  const transfers = useGet<Transfer[]>('/banking/transfers/pending', manager);
  const requests = useGet<AccessRequest[]>('/access/requests/pending', decides);
  const reviews = useGet<AccessReview[]>('/access/reviews', decides);
  const review = reviews.data?.[0];
  const items = useGet<ReviewItem[]>(`/access/reviews/${review?.id}/items`, decides && !!review && review.undecided > 0);
  const incidents = useGet<PageOf<Incident>>('/threats/incidents?status=OPEN&size=1', hasAny(session, SECURITY));
  const violations = useGet<Violation[]>('/compliance/violations?status=OPEN&size=100', hasAny(session, ['AUDITOR', 'ADMIN']));

  const tasks: Task[] = [];
  const open = incidents.data?.totalElements ?? 0;
  if (open > 0) {
    tasks.push({ key: 'incidents', count: open, icon: Siren, urgent: true, title: many(open, 'open incident'), to: '/incidents', action: 'Decide',
      text: 'An employee did something unusual. Read the evidence and decide if it is a real threat.' });
  }
  const waiting = transfers.data?.filter(transfer => transfer.initiatedBy !== session.username) ?? [];
  if (waiting.length > 0) {
    tasks.push({ key: 'transfers', count: waiting.length, icon: ArrowLeftRight, urgent: true, title: `${many(waiting.length, 'large transfer')} to approve`, to: '/transfers', action: 'Look at them',
      text: `${money(waiting.reduce((sum, transfer) => sum + transfer.amount, 0))} in total. The money doesn't move without you.` });
  }
  if (requests.data?.length) {
    tasks.push({ key: 'requests', count: requests.data.length, icon: ClipboardCheck, title: many(requests.data.length, 'role request'), to: '/approvals', action: 'Decide',
      text: `${[...new Set(requests.data.map(request => request.employee))].slice(0, 3).join(', ')} asked for access.` });
  }
  const undecided = items.data?.filter(item => !item.decision && item.employee !== session.username).length ?? 0;
  if (review && undecided > 0) {
    tasks.push({ key: 'review', count: undecided, icon: ListChecks, title: `${many(undecided, 'role')} to review`, to: '/reviews', action: 'Review',
      text: `Do these people still need their access? Decide until ${day(review.dueAt)}.` });
  }
  const broken = violations.data?.length ?? 0;
  if (broken > 0) {
    tasks.push({ key: 'violations', count: broken, icon: Scale, title: broken === 100 ? '100 or more broken rules' : many(broken, 'broken rule'), to: '/compliance', action: 'See how to fix',
      text: `About ${[...new Set(violations.data!.map(violation => violation.employee))].slice(0, 3).join(', ')}.` });
  }

  const all = [['Transfers', transfers], ['Role requests', requests], ['Access reviews', reviews], ['Access reviews', items],
    ['Incidents', incidents], ['Compliance', violations]] as const;
  return {
    tasks,
    loading: all.some(([, query]) => query.isLoading),
    failed: [...new Set(all.filter(([, query]) => query.error).map(([name]) => name))],
  };
}

/** An approved role only works after the browser gets a new token. */
function NewRole() {
  const session = useSession();
  const mine = useGet<AccessRequest[]>('/access/requests/mine');
  const update = useAction(reloadRoles);
  const held = session.roles as string[];
  const ready = mine.data?.find(request => request.active && !held.includes(request.role));
  const waiting = mine.data?.filter(request => request.status === 'PENDING') ?? [];
  return (
    <>
      {ready && (
        <Message tone="good" action={<button className="primary" disabled={update.isPending} onClick={() => update.mutate()}><KeyRound aria-hidden />Start using it</button>}>
          <p><strong>Your request was approved.</strong> The role {roleName(ready.role)} may be ready to use.</p>
        </Message>
      )}
      {waiting.length > 0 && (
        <Message><p>Your request for the role {waiting.map(request => roleName(request.role)).join(', ')} is waiting for a decision. You don't have to do anything.</p></Message>
      )}
      <Fault error={update.error} />
    </>
  );
}

const FIRST_STEPS: [Role, string[]][] = [
  ['ADMIN', ['Look at "Waiting for you" on this page. It shows everything that needs a decision.', 'Open one entry. Every page explains what happened and what your choices do.', 'Not sure? Press "How does this work?" at the top of a page.']],
  ['SECURITY_ANALYST', ['When someone behaves unusually, an alert appears in the corner. Press Open.', 'Read the evidence, and call the employee or their manager.', 'Decide: real threat or false alarm. You always write a short reason.']],
  ['AUDITOR', ['Open the Activity log to see who did what, or ask a question in plain English.', 'Under Activity log, one button checks that nobody changed the log.', 'Under Compliance you see broken rules, and download the PDF report.']],
  ['BRANCH_MANAGER', ['Large transfers and role requests wait for you on this page.', 'Check the details, then approve or reject. You never decide about your own.', 'Private customer data stays hidden until you give a reason.']],
  ['TELLER', ['Press "Find a customer" and open the person who is at your counter.', 'Press "Send money" next to their account.', 'Check the summary and confirm. Above ₹2,00,000, a manager approves too.']],
  ['LOAN_OFFICER', ['Press "Find a customer" to see accounts and balances.', 'Only open customers you need for your work: every look is recorded.', 'Something missing? Ask for a role under My access.']],
  ['EMPLOYEE', ['You can sign in, but you don\'t have a job role yet.', 'Open My access and choose the role that fits your work.', 'Your manager or an administrator decides. This page tells you when it is ready.']],
];
const SEEN = 'sentinel.welcome-seen';

function Welcome() {
  const session = useSession();
  const [seen, setSeen] = useState(() => localStorage.getItem(SEEN) === 'yes');
  if (seen) {
    return null;
  }
  const steps = FIRST_STEPS.find(([role]) => session.roles.includes(role))?.[1] ?? FIRST_STEPS.at(-1)![1];
  return (
    <Panel className="welcome" title="New here? This is how it works"
      actions={<button type="button" className="quiet" onClick={() => { localStorage.setItem(SEEN, 'yes'); setSeen(true); }}><X aria-hidden />Got it, hide this</button>}>
      <ol className="steps wide">{steps.map(step => <li key={step}>{step}</li>)}</ol>
    </Panel>
  );
}
