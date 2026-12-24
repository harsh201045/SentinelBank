import { Link } from 'react-router';
import { pageFor, useAlerts } from '../alerts';
import { useGet } from '../api';
import { time } from '../format';
import type { BlockedUser, EmployeeRisk, Incident, Page as PageOf } from '../types';
import { Loaded, Page, Panel, Stamp, Table } from '../ui';
import { ScoreBar } from './Employee';

export function SecurityPage() {
  const risks = useGet<EmployeeRisk[]>('/threats/employees');
  const open = useGet<PageOf<Incident>>('/threats/incidents?status=OPEN&size=1');
  const blocked = useGet<BlockedUser[]>('/threats/blocked');
  const { alerts, connection } = useAlerts();

  function reload() {
    void risks.refetch();
    void open.refetch();
    void blocked.refetch();
  }

  return (
    <Page title="Security desk" actions={<button type="button" onClick={reload}>Reload</button>}
      intro="Who needs attention now. A score of 50 opens an incident. Above 80, the employee is blocked.">
      <dl className="figures">
        <div><dt>Open incidents</dt><dd><Link to="/incidents">{open.data?.totalElements ?? '–'}</Link></dd></div>
        <div><dt>Blocked employees</dt><dd>{blocked.data?.length ?? '–'}</dd></div>
        <div><dt>Employees with a risk score</dt><dd>{risks.data?.length ?? '–'}</dd></div>
      </dl>
      <div className="columns">
        <Panel title="Risk scores">
          <Loaded query={risks} empty={{ when: list => list.length === 0, text: 'Nobody has a risk score right now.' }}>
            {list => (
              <ul className="risks">
                {list.map(risk => (
                  <li key={risk.employee}>
                    <div>
                      <Link to={`/employees/${risk.employee}`}>{risk.employee}</Link> {risk.blocked && <Stamp of="BLOCKED" />}
                    </div>
                    <ScoreBar score={risk.score} />
                    <p className="small">{risk.signals.map(signal => signal.description).join('. ')}</p>
                  </li>
                ))}
              </ul>
            )}
          </Loaded>
        </Panel>
        <Panel title="Latest alerts" note={connection === 'live' ? undefined : 'Not connected. New alerts will appear when the connection is back.'}>
          {alerts.length === 0 ? <p className="empty">No alerts yet.</p> : (
            <ul className="feed">
              {alerts.slice(0, 6).map(alert => (
                <li key={alert.id}>
                  <Stamp of={alert.severity} />
                  <p><Link to={pageFor(alert) ?? '/alerts'}>{alert.employee}</Link>: {alert.title}<br />
                    <span className="small">{time(alert.time)}</span></p>
                </li>
              ))}
            </ul>
          )}
        </Panel>
      </div>
      <Panel title="Blocked employees">
        <Loaded query={blocked} empty={{ when: list => list.length === 0, text: 'Nobody is blocked.' }}>
          {list => (
            <Table label="Blocked employees" head={['Employee', 'Since', 'Blocked by', 'Reason']}>
              {list.map(user => (
                <tr key={user.employee}>
                  <td><Link to={`/employees/${user.employee}`}>{user.employee}</Link></td>
                  <td>{time(user.blockedAt)}</td>
                  <td>{user.blockedBy}</td>
                  <td>{user.reason}</td>
                </tr>
              ))}
            </Table>
          )}
        </Loaded>
      </Panel>
    </Page>
  );
}
