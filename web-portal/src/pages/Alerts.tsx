import { useEffect } from 'react';
import { Link } from 'react-router';
import { pageFor, useAlerts } from '../alerts';
import { hasAny, useSession } from '../auth';
import { time } from '../format';
import { Page, Stamp } from '../ui';

const STATE = {
  live: 'Connected. New alerts appear here by themselves.',
  connecting: 'Connecting…',
  offline: 'Not connected. Trying again automatically.',
};

export function AlertsPage() {
  const { alerts, connection, markRead } = useAlerts();
  const compliance = hasAny(useSession(), ['AUDITOR', 'ADMIN']);
  // Whoever is on this page has seen them
  useEffect(markRead, [alerts]);
  return (
    <Page title="Live alerts" intro={<span className={`connection ${connection}`}>{STATE[connection]}</span>}>
      {alerts.length === 0 ? <p className="empty">No alerts yet.</p> : (
        <ol className="alerts">
          {alerts.map(alert => {
            const page = pageFor(alert) ?? (compliance ? '/compliance' : null);
            return (
              <li key={alert.id} className="panel">
                <div><Stamp of={alert.severity} /> <time dateTime={alert.time}>{time(alert.time)}</time></div>
                <h2>{alert.employee}: {alert.title}</h2>
                <ul>{alert.details.map((detail, i) => <li key={i}>{detail}</li>)}</ul>
                {page ? <Link to={page}>{alert.reference}</Link> : <span className="small">{alert.reference}</span>}
              </li>
            );
          })}
        </ol>
      )}
    </Page>
  );
}
