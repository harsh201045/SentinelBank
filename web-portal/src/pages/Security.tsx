import { ArrowRight, BellOff, RefreshCw, ShieldCheck } from 'lucide-react';
import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { pageFor, useAlerts } from '../alerts';
import { useGet } from '../api';
import { ago, count, time } from '../format';
import type { BlockedUser, EmployeeRisk, Incident, Page as PageOf } from '../types';
import { Empty, Loaded, Page, Panel, Person, Stamp, Table } from '../ui';
import { ScoreBar } from './Employee';

export function SecurityPage() {
  const risks = useGet<EmployeeRisk[]>('/threats/employees');
  const open = useGet<PageOf<Incident>>('/threats/incidents?status=OPEN&size=1');
  const blocked = useGet<BlockedUser[]>('/threats/blocked');
  const { alerts, connection } = useAlerts();
  const loading = risks.isFetching || open.isFetching || blocked.isFetching;

  function reload() {
    void risks.refetch();
    void open.refetch();
    void blocked.refetch();
  }
  const figures: [string, number | undefined, string, string][] = [
    ['Open incidents', open.data?.totalElements, 'wait for a decision', '/incidents'],
    ['Blocked employees', blocked.data?.length, "can't work right now", '#blocked'],
    ['Employees with a risk score', risks.data?.length, 'did something unusual', '#risks'],
  ];

  return (
    <Page title="Security desk" intro="Who needs attention now, highest risk first."
      actions={<button type="button" className="quiet" disabled={loading} onClick={reload}><RefreshCw aria-hidden />{loading ? 'Loading…' : 'Refresh'}</button>}
      guide={[
        'Everyone starts at 0. Unusual behaviour adds points, and the score halves every 4 hours.',
        'At 50, an incident opens and a person has to look at it. Above 80, the employee is blocked immediately.',
        'Open an employee to see the evidence. Open the incident to decide: real threat or false alarm.',
      ]}>
      <ul className="figures">
        {figures.map(([name, value, says, to]) => (
          <li key={name}><Figure to={to}><span>{name}</span><strong>{value === undefined ? '–' : count(value)}</strong>
            <span className="small">{says}</span></Figure></li>
        ))}
      </ul>
      <div className="columns">
        <div id="risks">
          <Panel title="Risk scores">
            <Loaded query={risks} empty={{ when: list => list.length === 0, show: <Empty icon={ShieldCheck} title="Everything is calm">Nobody has a risk score right now.</Empty> }}>
              {list => (
                <ul className="risks">
                  {list.map(risk => (
                    <li key={risk.employee}>
                      <div className="card-head">
                        <Person name={risk.employee} to={`/employees/${risk.employee}`} />
                        {risk.blocked && <Stamp of="BLOCKED" />}
                      </div>
                      <ScoreBar score={risk.score} />
                      <ul className="reasons">{risk.signals.slice(0, 3).map((signal, i) => <li key={i}>{signal.description}</li>)}</ul>
                      {risk.signals.length > 3 && <Link to={`/employees/${risk.employee}`}>All {risk.signals.length} reasons</Link>}
                    </li>
                  ))}
                </ul>
              )}
            </Loaded>
          </Panel>
        </div>
        <Panel title="Latest alerts" note={connection === 'offline' ? 'Not connected. New alerts appear when the connection is back.' : undefined}
          actions={alerts.length > 0 && <Link to="/alerts">All alerts</Link>}>
          {alerts.length === 0 ? <Empty icon={BellOff} title="No alerts yet">New ones appear here by themselves.</Empty> : (
            <ul className="links">
              {alerts.slice(0, 6).map(alert => (
                <li key={alert.id}><Link to={pageFor(alert) ?? '/alerts'}>
                  <Stamp of={alert.severity} />
                  <span><strong>{alert.employee}</strong> {alert.title}<span className="small" title={time(alert.time)}>{ago(alert.time)}</span></span>
                  <ArrowRight aria-hidden /></Link></li>
              ))}
            </ul>
          )}
        </Panel>
      </div>
      <div id="blocked">
        <Panel title="Blocked employees">
          <Loaded query={blocked} empty={{ when: list => list.length === 0, show: <Empty icon={ShieldCheck} title="Nobody is blocked" /> }}>
            {list => (
              <Table label="Blocked employees" head={['Employee', 'Since', 'Blocked by', 'Reason']}
                rows={list.map(user => ({ key: user.employee, cells: [
                  <Person name={user.employee} to={`/employees/${user.employee}`} />, time(user.blockedAt),
                  user.blockedBy.startsWith('system:') ? 'Automatic' : user.blockedBy, user.reason,
                ] }))} />
            )}
          </Loaded>
        </Panel>
      </div>
    </Page>
  );
}

/** Jumps down on this page, or opens another one. */
function Figure({ to, children }: { to: string; children: ReactNode }) {
  return to.startsWith('#') ? <a href={to}>{children}</a> : <Link to={to}>{children}</Link>;
}
