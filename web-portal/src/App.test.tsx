import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, render, screen, waitFor, within } from '@testing-library/react';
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

test('a teller starts at the customers, sees only their own pages and gets no live alerts', async () => {
  replies['GET /api/banking/customers'] = customers;
  open('/', 'ravi.teller', 'TELLER');
  expect(await screen.findByRole('link', { name: 'Asha Rao' })).toBeTruthy();
  expect(menu()).toEqual(['Customers', 'Transfers', 'My access']);
  expect(sockets).toHaveLength(0);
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
  const button = screen.getByRole('button', { name: 'Transfer money' });
  await userEvent.click(button);
  await screen.findByText(/No connection/);
  await userEvent.click(button);
  await screen.findByText('Not enough money');
  await userEvent.click(button);
  await screen.findByText(/when a branch manager approves/);

  const keys = sent.map(({ init }) => (init.headers as Record<string, string>)['Idempotency-Key']);
  expect(keys[1]).toBe(keys[0]);
  expect(keys[2]).not.toBe(keys[1]);
  expect(JSON.parse(sent[2].init.body as string)).toEqual({ fromAccount: 'SB10010001', toAccount: 'SB20010001', amount: 300000 });
});

test('a manager cannot approve their own transfer', async () => {
  const transfer = { fromAccount: 'SB10010001', toAccount: 'SB20010001', amount: 300000, note: null, createdAt: '2026-12-24T10:00:00Z' };
  replies['GET /api/banking/transfers/pending'] = { body: [
    { ...transfer, reference: 'TRF-1', initiatedBy: 'priya.manager' }, { ...transfer, reference: 'TRF-2', initiatedBy: 'ravi.teller' }] };
  open('/transfers', 'priya.manager', 'BRANCH_MANAGER');
  expect(await screen.findByText('Yours: someone else decides')).toBeTruthy();
  expect(screen.getAllByRole('button', { name: 'Approve' })).toHaveLength(1);
});

test('unmasked data needs a reason', async () => {
  const person = { customerNumber: 'C1001', fullName: 'Asha Rao', email: 'a@x.in', pan: 'XXXXX1234X', phone: 'XX', branch: 'MUMBAI', vip: false };
  replies['GET /api/banking/customers/C1001'] = { body: { ...person, aadhaar: 'XXXX-XXXX-5634', accounts: [] } };
  replies['POST /api/banking/customers/C1001/pii-access'] = { body: { ...person, aadhaar: '1234-1234-5634' } };
  open('/customers/C1001', 'priya.manager', 'BRANCH_MANAGER');
  await userEvent.click(await screen.findByRole('button', { name: 'Show unmasked data' }));
  const confirm = screen.getByRole('button', { name: 'Show data' }) as HTMLButtonElement;
  await userEvent.type(screen.getByLabelText('Reason'), 'too short');
  expect(confirm.disabled).toBe(true);
  await userEvent.type(screen.getByLabelText('Reason'), ', now longer');
  await userEvent.click(confirm);
  expect(await screen.findByText('1234-1234-5634')).toBeTruthy();
  await userEvent.click(screen.getByRole('button', { name: 'Hide personal data' }));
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

test('the chain is only drawn where the hashes fit', () => {
  const entry = (sequence: number, previousHash: string, hash: string) =>
    ({ sequence, previousHash, hash, actor: 'a', action: 'X', outcome: 'SUCCESS', occurredAt: '2026-12-24T10:00:00Z' }) as AuditEntry;
  render(<Chain entries={[entry(4, 'ccc', 'ddd'), entry(3, 'bbb', 'ccc'), entry(1, '000', 'aaa')]} />);
  expect(screen.getAllByRole('listitem').map(item => item.className)).toEqual(['linked', '', '']);
});
