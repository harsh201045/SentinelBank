import { ArrowRight, BellRing } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link } from 'react-router';
import { pageFor, useAlerts } from '../alerts';
import { hasAny, useSession } from '../auth';
import { ago, time } from '../format';
import { Choice, Empty, Page, Person, Stamp } from '../ui';

const STATE = {
  live: 'Connected. New alerts appear here by themselves.',
  connecting: 'Connecting…',
  offline: 'Not connected. Trying again automatically.',
};

export function AlertsPage() {
  const { alerts, connection, markRead } = useAlerts();
  const compliance = hasAny(useSession(), ['AUDITOR', 'ADMIN']);
  const [show, setShow] = useState<'ALL' | 'CRITICAL'>('ALL');
  // Whoever is on this page has seen them
  useEffect(markRead, [alerts]);
  const critical = alerts.filter(alert => alert.severity === 'CRITICAL');
  const shown = show === 'ALL' ? alerts : critical;
  return (
    <Page title="Live alerts" intro={<span className={`connection ${connection}`}>{STATE[connection]}</span>}
      guide={[
        'You can leave this page open. You can also work on any other page: a new alert then appears in the corner.',
        'Critical means that the employee is already blocked. High means that somebody should look soon.',
        'Press the button on an alert to see the evidence and decide.',
      ]}>
      {alerts.length === 0 ? <Empty icon={BellRing} title="No alerts yet">That is good news. You don't have to refresh this page.</Empty> : (
        <>
          <Choice label="Which alerts" value={show} onChange={setShow} options={[['ALL', `All ${alerts.length}`], ['CRITICAL', `Critical ${critical.length}`]]} />
          {shown.length === 0 && <Empty title="No critical alerts" />}
          <ol className="alerts">
            {shown.map(alert => {
              const page = pageFor(alert) ?? (compliance ? '/compliance' : null);
              return (
                <li key={alert.id} className={`panel ${alert.severity === 'CRITICAL' ? 'critical' : ''}`}>
                  <div className="card-head"><Stamp of={alert.severity} /><time className="small" dateTime={alert.time} title={time(alert.time)}>{ago(alert.time)}</time></div>
                  <Person name={alert.employee}>{alert.reference}</Person>
                  <h2>{alert.title}</h2>
                  <ul className="reasons">{alert.details.map((detail, i) => <li key={i}>{detail}</li>)}</ul>
                  {page && <Link className="button" to={page} aria-label={`Open ${alert.reference}`}>Open<ArrowRight aria-hidden /></Link>}
                </li>
              );
            })}
          </ol>
        </>
      )}
    </Page>
  );
}
