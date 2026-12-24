import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { freshToken } from './auth';
import type { Alert } from './types';

export type Connection = 'connecting' | 'live' | 'offline';

interface Alerts {
  alerts: Alert[];
  connection: Connection;
  unread: number;
  markRead: () => void;
}

const TOKEN_EXPIRED = 4401;
const KEEP = 200;

const AlertsContext = createContext<Alerts>({ alerts: [], connection: 'offline', unread: 0, markRead: () => {} });
export const useAlerts = () => useContext(AlertsContext);

/** One connection for the whole portal, so an analyst sees a new alert on every page. */
export function AlertsProvider({ enabled, children }: { enabled: boolean; children: ReactNode }) {
  const [alerts, setAlerts] = useState<Alert[]>([]);
  const [connection, setConnection] = useState<Connection>('connecting');
  const [readUntil, setReadUntil] = useState(() => Date.now());

  useEffect(() => {
    if (!enabled) {
      return;
    }
    let stopped = false;
    let socket: WebSocket | undefined;
    let timer: ReturnType<typeof setTimeout>;
    let failures = 0;

    async function connect() {
      let token: string;
      try {
        token = await freshToken();
      } catch {
        return retryLater();
      }
      if (stopped) {
        return;
      }
      const address = `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/api/alerts/live`;
      // Browsers can't send an Authorization header here. In the address, the token would end up in logs
      socket = new WebSocket(address, ['sentinelbank.alerts.v1', 'bearer.' + token]);
      socket.onopen = () => {
        failures = 0;
        setConnection('live');
      };
      socket.onmessage = message => {
        const alert = JSON.parse(message.data) as Alert;
        // The server repeats the latest alerts on every new connection
        setAlerts(known => (known.some(a => a.id === alert.id) ? known
          : [alert, ...known].sort((a, b) => b.time.localeCompare(a.time)).slice(0, KEEP)));
      };
      socket.onclose = event => {
        if (stopped) {
          return;
        }
        if (event.code === TOKEN_EXPIRED) {
          void connect(); // normal, every 5 minutes: continue with a new token
        } else {
          retryLater();
        }
      };
    }

    function retryLater() {
      if (stopped) {
        return;
      }
      setConnection('offline');
      timer = setTimeout(connect, Math.min(30_000, 2_000 * 2 ** failures++));
    }

    void connect();
    return () => {
      stopped = true;
      clearTimeout(timer);
      socket?.close();
    };
  }, [enabled]);

  const unread = alerts.filter(alert => Date.parse(alert.time) > readUntil).length;
  return (
    <AlertsContext value={{ alerts, connection, unread, markRead: () => setReadUntil(Date.now()) }}>
      {children}
    </AlertsContext>
  );
}

/** Alerts link to the API. This is the page that shows the same thing. */
export function pageFor(alert: Alert) {
  const incident = /^\/api\/threats\/incidents\/(\d+)$/.exec(alert.link);
  return incident ? `/incidents/${incident[1]}` : null;
}
