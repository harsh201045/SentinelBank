import { Download, ScanSearch, ShieldCheck } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { post, send, useAction, useGet, useSend, withParams } from '../api';
import { hasAny, useSession } from '../auth';
import { count, many, time, today, words } from '../format';
import { RULES, withRoleNames } from '../plain';
import type { CheckRun, Violation } from '../types';
import { Choice, Empty, Fault, Field, Loaded, Message, More, Page, Panel, Person, Stamp, Table } from '../ui';

const STATUS = [['OPEN', 'To fix'], ['RESOLVED', 'Fixed'], ['', 'All']] as const;

export function CompliancePage() {
  const admin = hasAny(useSession(), ['ADMIN']);
  const [status, setStatus] = useState<'OPEN' | 'RESOLVED' | ''>('OPEN');
  const violations = useGet<Violation[]>(withParams('/compliance/violations', { status, size: 100 }));
  const checks = useGet<CheckRun[]>('/compliance/checks');
  const check = useSend(() => post<CheckRun>('/compliance/checks'));
  const last = checks.data?.[0];

  return (
    <Page title="Compliance" intro="Does everybody only have the access that the bank's rules allow?"
      actions={admin && <button className="primary" disabled={check.isPending} onClick={() => check.mutate()}>
        <ScanSearch aria-hidden />{check.isPending ? 'Checking…' : 'Check now'}</button>}
      guide={[
        'Every morning at 7:00, the system compares the roles of all employees with the rules.',
        'Each broken rule below says what is wrong, why it matters and how to fix it.',
        'After you fixed something, it disappears with the next check. An administrator can also press "Check now".',
      ]}>
      <Fault error={check.error} />
      <Loaded query={checks}>
        {() => last === undefined ? <Message><p>No check has run yet. The first one runs at 7:00{admin && ', or press "Check now"'}.</p></Message>
          : last.openViolations === 0 ? <Message tone="good"><p><strong>All rules are met.</strong> {many(last.employeesChecked, 'employee')} checked, {time(last.finishedAt)}.</p></Message>
          : <Message tone="warn"><p><strong>{many(last.openViolations, 'broken rule')} to fix.</strong> {many(last.employeesChecked, 'employee')} checked, {time(last.finishedAt)}.</p></Message>}
      </Loaded>
      <Panel title="Broken rules" actions={<Choice label="Which broken rules" value={status} options={STATUS} onChange={setStatus} />}>
        <Loaded query={violations} empty={{ when: list => list.length === 0, show: status === 'OPEN'
          ? last ? <Empty icon={ShieldCheck} title="Nothing to fix" /> : <Empty title="Not checked yet">Broken rules appear here after the first check.</Empty>
          : <Empty title="Nothing here" /> }}>
          {list => (
            <ul className="cards">
              {list.map(violation => {
                const rule = RULES[violation.rule];
                return (
                  <li key={violation.id}>
                    <div className="card-head"><strong>{rule?.name ?? words(violation.rule)}</strong>{violation.resolvedAt ? <Stamp of="APPROVED">Fixed</Stamp> : <Stamp of={violation.severity} />}</div>
                    <Person name={violation.employee}>Found {time(violation.foundAt)}{violation.resolvedAt && `, fixed ${time(violation.resolvedAt)}`}</Person>
                    <p>{withRoleNames(violation.description)}</p>
                    {rule && !violation.resolvedAt && <dl className="why"><div><dt>Why it matters</dt><dd>{rule.why}</dd></div><div><dt>How to fix it</dt><dd>{rule.fix}</dd></div></dl>}
                  </li>
                );
              })}
            </ul>
          )}
        </Loaded>
      </Panel>
      <Report />
      {checks.data && checks.data.length > 0 && (
        <Panel>
          <More title="Earlier checks">
            <Table label="Earlier checks" head={['Finished', 'Started by', ...['Employees', 'New', 'Fixed', 'Still open'].map(name => ({ name, number: true }))]}
              rows={checks.data.slice(0, 10).map(run => ({ key: run.id, cells: [time(run.finishedAt), run.startedBy.startsWith('system') ? 'Automatic' : run.startedBy,
                count(run.employeesChecked), count(run.newViolations), count(run.resolved), count(run.openViolations)] }))} />
          </More>
        </Panel>
      )}
    </Page>
  );
}

interface Downloaded { hash: string; genuine: boolean }

/** Downloads the PDF and checks that it arrived exactly as the server made it. */
async function download({ from, to }: { from: string; to: string }): Promise<Downloaded> {
  const response = await send(withParams('/compliance/report', { from, to }));
  const pdf = await response.arrayBuffer();
  const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', pdf));
  const hash = Array.from(digest, byte => byte.toString(16).padStart(2, '0')).join('');
  const genuine = hash === response.headers.get('X-Report-SHA256');
  if (genuine) {
    const link = document.createElement('a');
    link.href = URL.createObjectURL(new Blob([pdf], { type: 'application/pdf' }));
    link.download = `compliance-${from}-to-${to}.pdf`;
    link.click();
    setTimeout(() => URL.revokeObjectURL(link.href), 10_000);
  }
  return { hash, genuine };
}

const date = (year: number, month: number, dayOfMonth: number) => new Date(Date.UTC(year, month, dayOfMonth)).toISOString().slice(0, 10);

/** The periods people usually need, so nobody has to fill in dates. */
export function period(kind: 'THIS' | 'LAST' | 'YEAR', now = today()) {
  const [year, month] = now.split('-').map(Number);
  return kind === 'THIS' ? { from: date(year, month - 1, 1), to: now }
    : kind === 'LAST' ? { from: date(year, month - 2, 1), to: date(year, month - 1, 0) }
    : { from: date(year, 0, 1), to: now };
}

const KINDS = [['THIS', 'This month'], ['LAST', 'Last month'], ['YEAR', 'This year'], ['OTHER', 'Choose dates']] as const;

function Report() {
  const [kind, setKind] = useState<(typeof KINDS)[number][0]>('THIS');
  const [{ from, to }, setDates] = useState(() => period('THIS'));
  const report = useAction(download);

  function submit(event: FormEvent) {
    event.preventDefault();
    report.mutate({ from, to });
  }

  return (
    <Panel title="Report for the auditors" note="A PDF with all broken rules and role changes of a period.">
      <form className="form wide" onSubmit={submit}>
        <Choice label="Period" value={kind} options={KINDS} onChange={next => { setKind(next); if (next !== 'OTHER') setDates(period(next)); }} />
        {kind === 'OTHER' && (
          <div className="inline">
            <Field label="From">{props => <input {...props} type="date" required max={to} value={from} onChange={e => setDates({ from: e.target.value, to })} />}</Field>
            <Field label="Until">{props => <input {...props} type="date" required min={from} max={today()} value={to} onChange={e => setDates({ from, to: e.target.value })} />}</Field>
          </div>
        )}
        <button disabled={report.isPending}><Download aria-hidden />{report.isPending ? 'Creating…' : 'Download PDF'}</button>
      </form>
      <Fault error={report.error} />
      {report.data && (report.data.genuine
        ? <Message tone="good" role="status"><p><strong>The report is in your downloads.</strong></p>
            <p className="small">Its fingerprint is also in the activity log, so nobody can change the file unnoticed: <code>{report.data.hash}</code></p></Message>
        : <Message tone="bad" role="alert"><p>The file was damaged on the way and was not saved. Download it again.</p></Message>)}
    </Panel>
  );
}
