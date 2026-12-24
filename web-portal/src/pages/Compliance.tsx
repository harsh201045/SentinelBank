import { useState, type FormEvent } from 'react';
import { post, send, useAction, useGet, useSend, withParams } from '../api';
import { hasAny, useSession } from '../auth';
import { time, today, words } from '../format';
import type { CheckRun, Violation } from '../types';
import { Fault, Field, Loaded, Page, Panel, Stamp, Table } from '../ui';

export function CompliancePage() {
  const admin = hasAny(useSession(), ['ADMIN']);
  const [status, setStatus] = useState('OPEN');
  const violations = useGet<Violation[]>(withParams('/compliance/violations', { status, size: 100 }));
  const checks = useGet<CheckRun[]>('/compliance/checks');
  const check = useSend(() => post<CheckRun>('/compliance/checks'));
  const last = checks.data?.[0];

  return (
    <Page title="Compliance" intro="Every morning at 7:00, the roles in Keycloak are compared with the bank's rules."
      actions={admin && <button className="primary" disabled={check.isPending} onClick={() => check.mutate()}>
        {check.isPending ? 'Checking…' : 'Check now'}</button>}>
      <Fault error={check.error} />
      <Panel title="Violations" note={last ? `Last check ${time(last.finishedAt)}: ${last.employeesChecked} employees.`
        : checks.data ? 'No check has run yet.' : undefined}>
        <div className="inline">
          <Field label="Show">
            {props => (
              <select {...props} value={status} onChange={event => setStatus(event.target.value)}>
                <option value="OPEN">Open</option><option value="RESOLVED">Resolved</option><option value="">All</option>
              </select>
            )}
          </Field>
        </div>
        <Loaded query={violations} empty={{ when: list => list.length === 0, text: 'No violations here.' }}>
          {list => (
            <Table label="Violations" head={['Severity', 'Employee', 'Rule', 'What is wrong', 'Found', 'Resolved']}>
              {list.map(violation => (
                <tr key={violation.id}>
                  <td><Stamp of={violation.severity} /></td>
                  <td>{violation.employee}</td>
                  <td>{words(violation.rule)}</td>
                  <td>{violation.description}</td>
                  <td>{time(violation.foundAt)}</td>
                  <td>{time(violation.resolvedAt)}</td>
                </tr>
              ))}
            </Table>
          )}
        </Loaded>
      </Panel>
      <Report />
      <Panel title="Recent checks">
        <Loaded query={checks} empty={{ when: list => list.length === 0, text: 'No check has run yet.' }}>
          {list => (
            <Table label="Recent checks" head={['Finished', 'Started by', <span className="num">Employees</span>, <span className="num">New</span>, <span className="num">Resolved</span>, <span className="num">Still open</span>]}>
              {list.slice(0, 10).map(run => (
                <tr key={run.id}>
                  <td>{time(run.finishedAt)}</td><td>{run.startedBy}</td><td className="num">{run.employeesChecked}</td>
                  <td className="num">{run.newViolations}</td><td className="num">{run.resolved}</td><td className="num">{run.openViolations}</td>
                </tr>
              ))}
            </Table>
          )}
        </Loaded>
      </Panel>
    </Page>
  );
}

interface Download { hash: string; genuine: boolean }

/** Downloads the PDF and checks that it arrived exactly as the server made it. */
async function download({ from, to }: { from: string; to: string }): Promise<Download> {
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

function Report() {
  const [from, setFrom] = useState(() => today().slice(0, 8) + '01');
  const [to, setTo] = useState(today);
  const report = useAction(download);

  function submit(event: FormEvent) {
    event.preventDefault();
    report.mutate({ from, to });
  }

  return (
    <Panel title="Report for the auditors" note="A PDF with all violations and role changes of the period.">
      <form className="inline" onSubmit={submit}>
        <Field label="From">{props => <input {...props} type="date" required max={to} value={from} onChange={e => setFrom(e.target.value)} />}</Field>
        <Field label="Until">{props => <input {...props} type="date" required min={from} max={today()} value={to} onChange={e => setTo(e.target.value)} />}</Field>
        <button disabled={report.isPending}>{report.isPending ? 'Creating…' : 'Download PDF'}</button>
      </form>
      <Fault error={report.error} />
      {report.data && (report.data.genuine
        ? <p className="small" role="status">Downloaded. Its fingerprint is also in the audit log, so changes can be proven:<br /><code>{report.data.hash}</code></p>
        : <p className="fault" role="alert">The file was damaged on the way and was not saved. Download it again.</p>)}
    </Panel>
  );
}
