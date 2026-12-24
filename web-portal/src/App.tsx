import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useState, type ReactNode } from 'react';
import { Link, Navigate, NavLink, Route, Routes, useLocation } from 'react-router';
import { AlertsProvider, pageFor, useAlerts } from './alerts';
import { useSuspended } from './api';
import { hasAny, logout, useSession } from './auth';
import { words } from './format';
import { NAVIGATION, PLACES, SECURITY } from './navigation';
import { AccessPage } from './pages/Access';
import { AlertsPage } from './pages/Alerts';
import { ApprovalsPage } from './pages/Approvals';
import { AskPage } from './pages/Ask';
import { AuditPage } from './pages/Audit';
import { CompliancePage } from './pages/Compliance';
import { CustomerPage, CustomersPage } from './pages/Customers';
import { EmployeePage } from './pages/Employee';
import { IncidentPage, IncidentsPage } from './pages/Incidents';
import { ReviewsPage } from './pages/Reviews';
import { SecurityPage } from './pages/Security';
import { TransfersPage } from './pages/Transfers';
import { PageErrors, Stamp } from './ui';

export function App() {
  const session = useSession();
  const suspended = useSuspended();
  const { pathname } = useLocation();
  const home = PLACES.find(place => hasAny(session, place.roles))?.path;

  if (suspended) {
    return <Suspended />;
  }
  if (!home) {
    return (
      <main className="notice">
        <h1>Your account has no access yet</h1>
        <p>Ask your administrator to give you the EMPLOYEE role.</p>
        <button className="primary" onClick={logout}>Sign out</button>
      </main>
    );
  }
  return (
    <AlertsProvider enabled={hasAny(session, SECURITY)}>
      <a className="skip" href="#content">Skip to content</a>
      <div className="layout">
        <Sidebar />
        <main id="content" tabIndex={-1}>
          <PageErrors key={pathname}>
          <Routes>
            <Route path="/" element={<Navigate to={home} replace />} />
            <Route path="/security" element={<Guard of="/security"><SecurityPage /></Guard>} />
            <Route path="/employees/:username" element={<Guard of="/security"><EmployeePage /></Guard>} />
            <Route path="/incidents" element={<Guard of="/incidents"><IncidentsPage /></Guard>} />
            <Route path="/incidents/:id" element={<Guard of="/incidents"><IncidentPage /></Guard>} />
            <Route path="/alerts" element={<Guard of="/alerts"><AlertsPage /></Guard>} />
            <Route path="/audit" element={<Guard of="/audit"><AuditPage /></Guard>} />
            <Route path="/ask" element={<Guard of="/ask"><AskPage /></Guard>} />
            <Route path="/compliance" element={<Guard of="/compliance"><CompliancePage /></Guard>} />
            <Route path="/customers" element={<Guard of="/customers"><CustomersPage /></Guard>} />
            <Route path="/customers/:number" element={<Guard of="/customers"><CustomerPage /></Guard>} />
            <Route path="/transfers" element={<Guard of="/transfers"><TransfersPage /></Guard>} />
            <Route path="/access" element={<Guard of="/access"><AccessPage /></Guard>} />
            <Route path="/approvals" element={<Guard of="/approvals"><ApprovalsPage /></Guard>} />
            <Route path="/reviews" element={<Guard of="/reviews"><ReviewsPage /></Guard>} />
            <Route path="*" element={<Nothing title="Page not found">There is nothing at this address.</Nothing>} />
          </Routes>
          </PageErrors>
        </main>
        <NewAlert />
      </div>
    </AlertsProvider>
  );
}

function Guard({ of, children }: { of: string; children: ReactNode }) {
  const session = useSession();
  const place = PLACES.find(p => p.path === of)!;
  return hasAny(session, place.roles) ? children : (
    <Nothing title="Not part of your role">
      {place.name} is for {place.roles.map(words).join(', ')}. If you need it for your work, request a role
      under <Link to="/access">My access</Link>.
    </Nothing>
  );
}

function Nothing({ title, children }: { title: string; children: ReactNode }) {
  return <div className="notice"><h1>{title}</h1><p>{children}</p></div>;
}

function Sidebar() {
  const session = useSession();
  const { unread } = useAlerts();
  const { pathname } = useLocation();
  const [open, setOpen] = useState(false);
  useEffect(() => setOpen(false), [pathname]);

  return (
    <div className={open ? 'sidebar open' : 'sidebar'}>
      <div className="brand">
        <Link to="/">SentinelBank</Link>
        <button type="button" className="menu" aria-expanded={open} aria-controls="menu" onClick={() => setOpen(!open)}>
          Menu{unread > 0 && ` (${unread})`}
        </button>
      </div>
      <div id="menu" className="menu-content">
        <nav aria-label="Main">
          {NAVIGATION.map(({ group, places }) => {
            const mine = places.filter(place => hasAny(session, place.roles));
            return mine.length > 0 && (
              <div key={group}>
                <h2>{group}</h2>
                <ul>
                  {mine.map(place => (
                    <li key={place.path}>
                      <NavLink to={place.path}>
                        {place.name}
                        {place.path === '/alerts' && unread > 0 &&
                          <span className="count" aria-label={`${unread} new`}>{unread}</span>}
                      </NavLink>
                    </li>
                  ))}
                </ul>
              </div>
            );
          })}
        </nav>
        <div className="me">
          <strong>{session.name}</strong>
          <span>{session.roles.filter(role => role !== 'EMPLOYEE' && PORTAL_ROLES.has(role)).map(words).join(', ') || 'Employee'}</span>
          {session.branches.length > 0 && <span>{session.branches.map(words).join(', ')} branch</span>}
          <button type="button" onClick={logout}>Sign out</button>
        </div>
      </div>
    </div>
  );
}

/** Keycloak adds technical roles of its own, which mean nothing to an employee. */
const PORTAL_ROLES = new Set<string>(
  ['TELLER', 'LOAN_OFFICER', 'LOAN_APPROVER', 'BRANCH_MANAGER', 'SECURITY_ANALYST', 'AUDITOR', 'ADMIN']);

/** The newest unread alert, on every page except the one that lists them all. */
function NewAlert() {
  const { alerts, unread, markRead } = useAlerts();
  const { pathname } = useLocation();
  const alert = alerts[0];
  const visible = unread > 0 && alert && pathname !== '/alerts' && pathname !== pageFor(alert);
  return (
    <div className="toast-area" role="status">
      {visible && (
        <div className="toast">
          <Stamp of={alert.severity} />
          <p><strong>{alert.employee}</strong><br />{alert.title}</p>
          <div className="actions">
            <Link to={pageFor(alert) ?? '/alerts'} onClick={markRead}>Open</Link>
            <button type="button" onClick={markRead}>Dismiss</button>
          </div>
        </div>
      )}
    </div>
  );
}

function Suspended() {
  const queries = useQueryClient();
  // Nothing about customers stays on the screen or in memory
  useEffect(() => queries.clear(), [queries]);
  return (
    <main className="notice">
      <Stamp of="BLOCKED" />
      <h1>Your access is suspended</h1>
      <p>Unusual activity was recorded on your account, so all requests are refused. This happens automatically,
        and a person from the security team reviews every case. Please contact them.</p>
      <div className="actions">
        <button className="primary" onClick={() => window.location.assign('/')}>Check again</button>
        <button onClick={logout}>Sign out</button>
      </div>
    </main>
  );
}
