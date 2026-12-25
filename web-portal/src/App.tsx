import { useQueryClient } from '@tanstack/react-query';
import { Ban, CircleQuestionMark, LogOut, MapPin, Menu, Moon, Search, Sun, X } from 'lucide-react';
import { useEffect, useState, type ReactNode } from 'react';
import { Link, NavLink, Route, Routes, useLocation } from 'react-router';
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
import { HelpPage } from './pages/Help';
import { HomePage } from './pages/Home';
import { IncidentPage, IncidentsPage } from './pages/Incidents';
import { ReviewsPage } from './pages/Reviews';
import { SecurityPage } from './pages/Security';
import { TransfersPage } from './pages/Transfers';
import { roleName, ROLES } from './plain';
import { QuickSearch } from './QuickSearch';
import { switchTheme, useTheme } from './theme';
import { Notifications, PageErrors, Person, Stamp } from './ui';

export function App() {
  const session = useSession();
  const suspended = useSuspended();
  const { pathname } = useLocation();
  const [searching, setSearching] = useState(false);

  useEffect(() => {
    function key(event: KeyboardEvent) {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        setSearching(open => open || document.querySelector('dialog[open]') === null);
      }
    }
    window.addEventListener('keydown', key);
    return () => window.removeEventListener('keydown', key);
  }, []);
  // A new page starts at the top, like on any website
  useEffect(() => { document.documentElement.scrollTop = 0; }, [pathname]);

  if (suspended) {
    return <Suspended />;
  }
  if (!PLACES.some(place => hasAny(session, place.roles))) {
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
      <Notifications>
        <a className="skip" href="#content">Skip to content</a>
        <div className="layout">
          <Sidebar />
          <div className="work">
            <Topbar onSearch={() => setSearching(true)} />
            <main id="content" tabIndex={-1}>
              <PageErrors key={pathname}>
              <Routes>
                <Route path="/" element={<HomePage />} />
                <Route path="/help" element={<HelpPage />} />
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
                <Route path="*" element={<Nothing title="Page not found">There is nothing at this address. <Link to="/">Go to the start page</Link></Nothing>} />
              </Routes>
              </PageErrors>
            </main>
          </div>
          <NewAlert />
        </div>
        {searching && <QuickSearch onClose={() => setSearching(false)} />}
      </Notifications>
    </AlertsProvider>
  );
}

function Guard({ of, children }: { of: string; children: ReactNode }) {
  const session = useSession();
  const place = PLACES.find(p => p.path === of)!;
  return hasAny(session, place.roles) ? children : (
    <Nothing title="Not part of your role">
      {place.name} is for: {place.roles.map(roleName).join(', ')}. If you need it for your work, ask for a role
      under <Link to="/access">My access</Link>.
    </Nothing>
  );
}

function Nothing({ title, children }: { title: string; children: ReactNode }) {
  return <div className="notice"><h1>{title}</h1><p>{children}</p></div>;
}

function Topbar({ onSearch }: { onSearch: () => void }) {
  const theme = useTheme();
  return (
    <div className="topbar">
      <button type="button" className="search" onClick={onSearch}>
        <Search aria-hidden /><span>What do you want to do?</span><kbd>Ctrl K</kbd>
      </button>
      <div className="actions">
        <button type="button" className="icon" onClick={switchTheme} aria-label={theme === 'dark' ? 'Switch to light' : 'Switch to dark'}
          title={theme === 'dark' ? 'Switch to light' : 'Switch to dark'}>
          {theme === 'dark' ? <Sun aria-hidden /> : <Moon aria-hidden />}
        </button>
        <Link className="button quiet" to="/help"><CircleQuestionMark aria-hidden /><span>Help</span></Link>
      </div>
    </div>
  );
}

function Sidebar() {
  const session = useSession();
  const { unread } = useAlerts();
  const { pathname } = useLocation();
  const [open, setOpen] = useState(false);
  useEffect(() => setOpen(false), [pathname]);
  // Keycloak adds technical roles of its own, which mean nothing to an employee
  const roles = session.roles.filter(role => role !== 'EMPLOYEE' && role in ROLES).map(roleName);

  return (
    <div className={open ? 'sidebar open' : 'sidebar'}>
      <div className="brand">
        <Link to="/"><img src="/icon.svg" alt="" width="32" height="32" />SentinelBank</Link>
        <button type="button" className="menu" aria-expanded={open} aria-controls="menu" onClick={() => setOpen(!open)}>
          {open ? <X aria-hidden /> : <Menu aria-hidden />}Menu{unread > 0 && ` (${unread})`}
        </button>
      </div>
      <div id="menu" className="menu-content">
        <nav aria-label="Main">
          {NAVIGATION.map(({ group, places }) => {
            const mine = places.filter(place => hasAny(session, place.roles));
            return mine.length > 0 && (
              <div key={group}>
                {group && <h2>{group}</h2>}
                <ul>
                  {mine.map(place => (
                    <li key={place.path}>
                      <NavLink to={place.path} end={place.path === '/'}
                        className={({ isActive }) => (isActive || place.path === '/security' && pathname.startsWith('/employees/') ? 'active' : '')}>
                        <place.icon aria-hidden /><span>{place.name}</span>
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
          <Person name={session.name}>{roles.join(', ') || 'Employee'}</Person>
          {session.branches.length > 0 && <span className="small"><MapPin aria-hidden />{session.branches.map(words).join(', ')} branch</span>}
          <button type="button" onClick={logout}><LogOut aria-hidden />Sign out</button>
        </div>
      </div>
    </div>
  );
}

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
            <Link className="button primary" to={pageFor(alert) ?? '/alerts'} onClick={markRead}>Open</Link>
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
      <Ban aria-hidden />
      <h1>Your access is suspended</h1>
      <p>Something unusual was recorded on your account, so the system stopped all your requests. This happens automatically
        and doesn't mean that you did something wrong.</p>
      <ol className="steps">
        <li>Contact the security team and tell them what you were working on.</li>
        <li>A person looks at your case and decides.</li>
        <li>Then press "Check again" to continue your work.</li>
      </ol>
      <div className="actions">
        <button className="primary" onClick={() => window.location.assign('/')}>Check again</button>
        <button onClick={logout}>Sign out</button>
      </div>
    </main>
  );
}
