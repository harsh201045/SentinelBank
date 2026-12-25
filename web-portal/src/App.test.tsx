import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { App } from './App';
import type { Role, Session } from './auth';
import { Chain } from './pages/Audit';
import type { AuditEntry } from './types';

let session: Session;
vi.mock('./auth', async original => ({ ...(await original<object>()), useSession: () => session }));

type Reply = { status?: number; body?: unknown } | Error;
let replies: Record<string, Reply | Reply[]>;
let sent: { path: string; init: RequestInit }[];
let sockets: FakeSocket[];

class FakeSocket {
  onopen?: () => void;
  onmessage?: (event: { data: string }) => void;
  onclose?: (event: { code: number }) => void;
  close = vi.fn();
  constructor(readonly url: string, readonly protocols: string[]) {
    sockets.push(this);
  }
}

beforeEach(() => {
  replies = {};
  sent = [];
  sockets = [];
  vi.stubGlobal('WebSocket', FakeSocket);
  vi.stubGlobal('fetch', async (path: string, init: RequestInit) => {
    sent.push({ path, init });
    const known = replies[`${init.method} ${path.split('?')[0]}`];
    const reply = Array.isArray(known) ? known.shift() : known;
    if (reply instanceof Error) {
      throw reply;
    }
    return new Response(JSON.stringify(reply?.body ?? []), { status: reply?.status ?? 200 });
  });
});
afterEach(() => vi.unstubAllGlobals());

function open(path: string, username: string, ...roles: Role[]) {
  session = { username, name: username, roles: ['EMPLOYEE', ...roles], branches: [] };
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[path]}><App /></MemoryRouter>
    </QueryClientProvider>,
  );
}

const menu = () => within(screen.getByRole('navigation', { name: 'Main' })).getAllByRole('link').map(link => link.textContent);
const customers = { body: { content: [{ customerNumber: 'C1001', fullName: 'Asha Rao', branch: 'MUMBAI', vip: true, pan: 'XXXXX1234X' }], page: 0, size: 20, totalElements: 1 } };

test('a teller sees only their own pages and gets no live alerts', async () => {
  open('/', 'ravi.teller', 'TELLER');
  expect(await screen.findByText('Nothing is waiting for you.')).toBeTruthy();
  expect(menu()).toEqual(['Home', 'Customers', 'Transfers', 'My access']);
  expect(sockets).toHaveLength(0);
});

test('looking at the start page is never recorded', async () => {
  for (const role of ['TELLER', 'LOAN_OFFICER', 'BRANCH_MANAGER', 'SECURITY_ANALYST', 'AUDITOR', 'ADMIN'] as const) {
    open('/', 'someone', role);
    await waitFor(() => expect(screen.queryByText(/Looking for work/)).toBeNull());
    cleanup();
  }
  expect(sent.length).toBeGreaterThan(5);
  // These four write to the activity log on every call, and customers also raise the risk score
  expect(sent.filter(({ path }) => /^\/api\/(banking\/(customers|accounts)|audit|ai)/.test(path))).toEqual([]);
});

test('the start page counts what waits for a decision, without the own transfers', async () => {
  const transfer = { fromAccount: 'SB10010001', toAccount: 'SB20010001', note: null, createdAt: '2026-12-24T10:00:00Z' };
  replies['GET /api/banking/transfers/pending'] = { body: [
    { ...transfer, reference: 'TRF-1', amount: 300000, initiatedBy: 'priya.manager' }, { ...transfer, reference: 'TRF-2', amount: 250000, initiatedBy: 'ravi.teller' }] };
  replies['GET /api/access/reviews'] = { status: 500, body: { status: 500, error: 'Internal Server Error' } };
  open('/', 'priya.manager', 'BRANCH_MANAGER');
  expect(await screen.findByText('1 thing is waiting for you.')).toBeTruthy();
  expect(screen.getByText('1 large transfer to approve')).toBeTruthy();
  expect(screen.getByText(/₹2,50,000.00 in total/)).toBeTruthy();
  expect(screen.getByText(/Access reviews can't be reached/)).toBeTruthy();
});

test('the quick search finds pages by what people want to do, with the keyboard', async () => {
  replies['GET /api/banking/customers/C1001'] = { status: 404, body: { error: 'not_found', message: 'Customer not found' } };
  open('/help', 'ravi.teller', 'TELLER');
  await userEvent.keyboard('{Control>}k{/Control}');
  const input = screen.getByRole('combobox', { name: 'What do you want to do?' });
  await userEvent.type(input, 'incident');
  expect(screen.queryAllByRole('option')).toHaveLength(0); // not part of this role
  await userEvent.clear(input);
  await userEvent.type(input, 'payment{Enter}');
  expect(screen.getByRole('heading', { name: 'Transfers' })).toBeTruthy();

  await userEvent.keyboard('{Control>}k{/Control}');
  await userEvent.type(screen.getByRole('combobox', { name: 'What do you want to do?' }), 'c1001{Enter}');
  expect(await screen.findByText('Customer not found')).toBeTruthy();
});

test('finding a customer by name asks the server nothing', async () => {
  replies['GET /api/banking/customers'] = { body: { ...customers.body, totalElements: 2, content: [...customers.body.content,
    { customerNumber: 'C1002', fullName: 'Meera Nair', branch: 'MUMBAI', vip: false, pan: 'XXXXX1235X' }] } };
  open('/customers', 'ravi.teller', 'TELLER');
  await screen.findByRole('link', { name: 'Asha Rao' });
  await userEvent.type(screen.getByLabelText('Find by name or number'), 'meera');
  expect(screen.queryByRole('link', { name: 'Asha Rao' })).toBeNull();
  expect(screen.getByRole('link', { name: 'Meera Nair' })).toBeTruthy();
  expect(sent).toHaveLength(1);
});

test('an address outside the own role shows an explanation and asks the server nothing', () => {
  open('/audit', 'ravi.teller', 'TELLER');
  expect(screen.getByRole('heading', { name: 'Not part of your role' })).toBeTruthy();
  expect(sent).toHaveLength(0);
});

test('every request carries the token', async () => {
  replies['GET /api/banking/customers'] = customers;
  open('/customers', 'ravi.teller', 'TELLER');
  await waitFor(() => expect(sent).toHaveLength(1));
  expect((sent[0].init.headers as Record<string, string>).Authorization).toBe('Bearer test-token');
});

test('a blocked employee sees only that they are suspended', async () => {
  replies['GET /api/banking/customers'] = customers;
  open('/customers', 'ravi.teller', 'TELLER');
  await userEvent.type(await screen.findByLabelText('Find by PAN'), 'ABCDE1234F');
  replies['GET /api/banking/customers/search'] = { status: 403, body: { error: 'access_suspended', message: 'Suspended' } };
  await userEvent.click(screen.getByRole('button', { name: 'Find customer' }));
  expect(await screen.findByRole('heading', { name: 'Your access is suspended' })).toBeTruthy();
  expect(screen.queryByText('Asha Rao')).toBeNull();

  // Leave the suspended state for the next test: a request that works again
  const { request } = await import('./api');
  replies['GET /api/ok'] = {};
  await act(() => request('/ok'));
});

test('searching by PAN does not record another look at the customer list', async () => {
  replies['GET /api/banking/customers'] = customers;
  replies['GET /api/banking/customers/search'] = { status: 404, body: { error: 'not_found', message: 'Customer not found', correlationId: 'abc-1' } };
  open('/customers', 'ravi.teller', 'TELLER');
  await userEvent.type(await screen.findByLabelText('Find by PAN'), 'ABCDE1234F');
  await userEvent.click(screen.getByRole('button', { name: 'Find customer' }));
  expect(await screen.findByText('Customer not found')).toBeTruthy();
  expect(screen.getByText('abc-1')).toBeTruthy();
  expect(sent.filter(({ path }) => path.startsWith('/api/banking/customers?'))).toHaveLength(1);
});

test('a transfer sent again after a lost connection keeps its key, a refused one gets a new key', async () => {
  replies['POST /api/banking/transfers'] = [
    new TypeError('network'),
    { status: 422, body: { error: 'business_rule_violation', message: 'Not enough money' } },
    { body: { reference: 'TRF-1', status: 'PENDING_APPROVAL', amount: 300000, fromAccount: 'SB10010001', toAccount: 'SB20010001' } },
  ];
  open('/transfers', 'ravi.teller', 'TELLER');
  await userEvent.type(screen.getByLabelText('From account'), 'sb10010001');
  await userEvent.type(screen.getByLabelText('To account'), 'SB20010001');
  await userEvent.type(screen.getByLabelText('Amount in rupees'), '300000');
  await userEvent.click(screen.getByRole('button', { name: 'Continue' }));
  expect(sent).toHaveLength(0); // nothing moves before the check
  expect(screen.getByText('3 lakh rupees')).toBeTruthy();
  const button = screen.getByRole('button', { name: 'Send for approval' });
  await userEvent.click(button);
  await screen.findByText(/No connection/);
  await userEvent.click(button);
  await screen.findByText('Not enough money');
  await userEvent.click(button);
  await screen.findByText(/The money moves when a branch manager approves/);

  const keys = sent.map(({ init }) => (init.headers as Record<string, string>)['Idempotency-Key']);
  expect(keys[1]).toBe(keys[0]);
  expect(keys[2]).not.toBe(keys[1]);
  expect(JSON.parse(sent[2].init.body as string)).toEqual({ fromAccount: 'SB10010001', toAccount: 'SB20010001', amount: 300000 });
});

test('a manager cannot approve their own transfer, and confirms the others', async () => {
  const transfer = { fromAccount: 'SB10010001', toAccount: 'SB20010001', amount: 300000, note: null, createdAt: '2026-12-24T10:00:00Z' };
  replies['GET /api/banking/transfers/pending'] = { body: [
    { ...transfer, reference: 'TRF-1', initiatedBy: 'priya.manager' }, { ...transfer, reference: 'TRF-2', initiatedBy: 'ravi.teller' }] };
  open('/transfers', 'priya.manager', 'BRANCH_MANAGER');
  expect(await screen.findByText('This is yours, so someone else has to decide.')).toBeTruthy();
  await userEvent.click(screen.getByRole('button', { name: 'Approve' })); // fails if there are two
  expect(sent.some(({ init }) => init.method === 'POST')).toBe(false);
  await userEvent.click(screen.getByRole('button', { name: 'Approve and send' }));
  expect(await screen.findByText('₹3,00,000.00 approved and sent')).toBeTruthy();
  expect(sent.filter(({ init }) => init.method === 'POST').map(({ path }) => path)).toEqual(['/api/banking/transfers/TRF-2/approve']);
});

test('unmasked data needs a reason', async () => {
  const person = { customerNumber: 'C1001', fullName: 'Asha Rao', email: 'a@x.in', pan: 'XXXXX1234X', phone: 'XX', branch: 'MUMBAI', vip: false };
  replies['GET /api/banking/customers/C1001'] = { body: { ...person, aadhaar: 'XXXX-XXXX-5634', accounts: [] } };
  replies['POST /api/banking/customers/C1001/pii-access'] = { body: { ...person, aadhaar: '1234-1234-5634' } };
  open('/customers/C1001', 'priya.manager', 'BRANCH_MANAGER');
  await userEvent.click(await screen.findByRole('button', { name: 'Show full details' }));
  const confirm = screen.getByRole('button', { name: 'Show details' }) as HTMLButtonElement;
  await userEvent.type(screen.getByLabelText('Reason'), 'too short');
  expect(confirm.disabled).toBe(true);
  await userEvent.type(screen.getByLabelText('Reason'), ', now longer');
  await userEvent.click(confirm);
  expect(await screen.findByText('1234-1234-5634')).toBeTruthy();
  await userEvent.click(screen.getByRole('button', { name: 'Hide details' }));
  expect(screen.queryByText('1234-1234-5634')).toBeNull();
});

test('live alerts arrive once, and the connection continues when the token expires', async () => {
  replies['GET /api/threats/incidents'] = { body: { content: [], totalElements: 0 } };
  open('/incidents', 'sam.analyst', 'SECURITY_ANALYST');
  await waitFor(() => expect(sockets).toHaveLength(1));
  expect(sockets[0].url).not.toContain('test-token');
  expect(sockets[0].protocols).toEqual(['sentinelbank.alerts.v1', 'bearer.test-token']);

  const alert = JSON.stringify({ id: '1', severity: 'CRITICAL', employee: 'ravi.teller', title: 'Employee blocked', details: [], reference: 'Incident 7',
    link: '/api/threats/incidents/7', time: new Date(Date.now() + 1000).toISOString() });
  act(() => { sockets[0].onopen!(); sockets[0].onmessage!({ data: alert }); });
  expect(screen.getByLabelText('1 new')).toBeTruthy();
  expect(within(screen.getByRole('status', { name: '' })).getByRole('link', { name: 'Open' }).getAttribute('href')).toBe('/incidents/7');

  act(() => sockets[0].onclose!({ code: 4401 }));
  await waitFor(() => expect(sockets).toHaveLength(2));
  act(() => { sockets[1].onopen!(); sockets[1].onmessage!({ data: alert }); });
  expect(screen.getByLabelText('1 new')).toBeTruthy();
});

test('an answer the page cannot read shows an error instead of a blank page', async () => {
  vi.spyOn(console, 'error').mockImplementation(() => {});
  replies['GET /api/banking/customers'] = { body: { unexpected: true } };
  open('/customers', 'ravi.teller', 'TELLER');
  expect(await screen.findByRole('heading', { name: "This page can't be shown" })).toBeTruthy();
  expect(menu()).toContain('My access');
});

test('a service that is not running is explained', async () => {
  replies['GET /api/banking/customers'] = { status: 500, body: { status: 500, error: 'Internal Server Error' } };
  open('/customers', 'ravi.teller', 'TELLER');
  expect(await screen.findByText(/isn't running right now/)).toBeTruthy();
});

test('AI text is shown as text, never as HTML', async () => {
  replies['POST /api/ai/logs/ask'] = { body: { question: 'Who?', interpretation: 'x', answer: '<img src=x alt="injected">', filters: {},
    result: { total: 0, byEmployee: {}, byAction: {}, events: [] } } };
  open('/ask', 'neha.auditor', 'AUDITOR');
  await userEvent.type(screen.getByLabelText('Question'), 'Who was it?');
  await userEvent.click(screen.getByRole('button', { name: 'Ask' }));
  expect(await screen.findByText('<img src=x alt="injected">')).toBeTruthy();
  expect(screen.queryByAltText('injected')).toBeNull();
});

test('the activity log is searched with plain words, and a filter can be removed', async () => {
  replies['GET /api/audit/logs'] = { body: { content: [], page: 0, size: 25, totalElements: 0 } };
  open('/audit', 'sam.analyst', 'SECURITY_ANALYST');
  await userEvent.type(await screen.findByLabelText('Employee'), ' Ravi.Teller ');
  await userEvent.selectOptions(screen.getByLabelText('What happened'), 'Opened a customer');
  await userEvent.click(screen.getByRole('button', { name: 'Search' }));
  await waitFor(() => expect(sent.at(-1)!.path).toContain('actor=ravi.teller&action=VIEW_CUSTOMER'));
  await userEvent.click(screen.getByRole('button', { name: 'Remove filter Employee: ravi.teller' }));
  await waitFor(() => expect(sent.at(-1)!.path).toMatch(/\?action=VIEW_CUSTOMER&page=0/));
});

test('a role that conflicts with an own role shows a warning, and the server decides', async () => {
  replies['GET /api/access/roles'] = { body: ['TELLER', 'LOAN_APPROVER', 'AUDITOR'] };
  replies['POST /api/access/requests'] = { status: 409, body: { error: 'separation_of_duties', message: 'These roles conflict' } };
  open('/access', 'anita.loans', 'LOAN_OFFICER');
  await userEvent.click(await screen.findByRole('radio', { name: /^Teller/ }));
  expect(screen.queryByText(/can't be combined/)).toBeNull();
  await userEvent.click(screen.getByRole('radio', { name: /^Loan approver/ }));
  expect(screen.getByText(/can't be combined with your role Loan officer/)).toBeTruthy();
  await userEvent.type(screen.getByLabelText('Why do you need it?'), 'I also want to approve');
  await userEvent.click(screen.getByRole('button', { name: 'Send request' }));
  expect(await screen.findByText('These roles conflict')).toBeTruthy();
});

test('a decision about an incident explains itself and needs a reason', async () => {
  const incident = { id: 7, employee: 'ravi.teller', status: 'OPEN', severity: 'CRITICAL', peakScore: 95, openedAt: '2026-12-24T10:00:00Z' };
  replies['GET /api/threats/incidents/7'] = { body: { incident, employeeBlocked: true, signals: [] } };
  open('/incidents/7', 'sam.analyst', 'SECURITY_ANALYST');
  await userEvent.click(await screen.findByRole('button', { name: 'Confirm threat' }));
  const dialog = within(screen.getByRole('dialog'));
  expect(dialog.getByText(/the employee is blocked until someone unblocks them/)).toBeTruthy();
  await userEvent.type(dialog.getByLabelText('Reason'), 'No explanation given');
  await userEvent.click(dialog.getByRole('button', { name: 'Confirm threat' }));
  await waitFor(() => expect(sent.some(({ init }) => init.method === 'POST')).toBe(true));
  expect(JSON.parse(sent.find(({ init }) => init.method === 'POST')!.init.body as string)).toEqual({ verdict: 'CONFIRMED_THREAT', note: 'No explanation given' });
});

test('compliance does not say that all is well before anything was checked', async () => {
  open('/compliance', 'neha.auditor', 'AUDITOR');
  expect(await screen.findByText('Not checked yet')).toBeTruthy();
  expect(screen.queryByText('Nothing to fix')).toBeNull();
});

test('a log entry names what it was done to, but repeats nothing', () => {
  const entry = (sequence: number, resourceId: string | null) =>
    ({ sequence, resourceId, hash: 'h' + sequence, previousHash: 'x', actor: 'ravi.teller', action: 'VIEW_CUSTOMER', outcome: 'SUCCESS', occurredAt: '2026-12-24T10:00:00Z' }) as AuditEntry;
  const { container } = render(<Chain entries={[entry(5, 'C1001'), entry(4, '12'), entry(3, 'ravi.teller'), entry(2, '*'), entry(1, null)]} />);
  expect([...container.querySelectorAll('.what code')].map(code => code.textContent)).toEqual(['C1001', '#12']);
});

test('the chain is only drawn where the hashes fit', () => {
  const entry = (sequence: number, previousHash: string, hash: string) =>
    ({ sequence, previousHash, hash, actor: 'a', action: 'X', outcome: 'SUCCESS', occurredAt: '2026-12-24T10:00:00Z' }) as AuditEntry;
  render(<Chain entries={[entry(4, 'ccc', 'ddd'), entry(3, 'bbb', 'ccc'), entry(1, '000', 'aaa')]} />);
  expect(screen.getAllByRole('listitem').map(item => item.className)).toEqual(['linked', '', '']);
});
