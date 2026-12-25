import { Eye, EyeOff, Search, Send, UserSearch, Wallet } from 'lucide-react';
import { useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { post, request, useAction, useGet, withParams } from '../api';
import { hasAny, useSession } from '../auth';
import { many, money, words } from '../format';
import type { CustomerDetail, CustomerPii, CustomerSummary, Page as PageOf } from '../types';
import { Empty, Facts, Fault, Field, Loaded, Message, Page, Pager, Panel, Person, ReasonDialog, Stamp, Table } from '../ui';

const SIZE = 20;
const PAN = /^[A-Z]{5}[0-9]{4}[A-Z]$/;

export function CustomersPage() {
  const [page, setPage] = useState(0);
  const [name, setName] = useState('');
  const customers = useGet<PageOf<CustomerSummary>>(withParams('/banking/customers', { page, size: SIZE }));
  const all = !customers.data || customers.data.totalElements <= customers.data.content.length;
  return (
    <Page title="Customers" intro="The customers of your branch."
      guide={[
        'Type a name to shorten the list, or use the PAN if the customer has it with them.',
        'Click a name to see accounts, balances and contact details. Private numbers are partly hidden.',
        'Only open customers you need for your work. Every list and every customer you open is recorded.',
      ]}>
      <Panel className="find">
        <div className="pair">
          <Field label={all ? 'Find by name or number' : 'Find by name or number on this page'} hint="The list below gets shorter while you type.">
            {props => <input {...props} type="search" autoComplete="off" placeholder="Sharma" value={name} onChange={event => setName(event.target.value)} />}
          </Field>
          <PanSearch />
        </div>
      </Panel>
      <Panel>
        <Loaded query={customers} empty={{ when: data => data.totalElements === 0, show: <Empty title="No customers yet">Your branch has no customers.</Empty> }}>
          {data => {
            const typed = name.trim().toLowerCase();
            const found = data.content.filter(customer => `${customer.fullName} ${customer.customerNumber}`.toLowerCase().includes(typed));
            return (
              <>
                <p className="note" aria-live="polite">{typed ? `${found.length} of ${data.content.length} shown` : many(data.totalElements, 'customer')}</p>
                {found.length === 0 ? (
                  <Empty icon={UserSearch} title={`Nobody here is called "${name.trim()}"`}>
                    {all ? 'Check the spelling, or use the PAN.' : 'Look on the other pages, or use the PAN.'}
                  </Empty>
                ) : (
                  <Table label="Customers" head={['Name', 'Number', 'PAN', 'Branch', { name: 'Accounts', hidden: true }]}
                    rows={found.map(customer => ({ key: customer.customerNumber, cells: [
                      <><Person name={customer.fullName} to={`/customers/${customer.customerNumber}`} />{customer.vip && <Stamp of="VIP" />}</>,
                      <code>{customer.customerNumber}</code>, <code>{customer.pan}</code>, words(customer.branch),
                      <Link to={`/customers/${customer.customerNumber}`} aria-label={`Accounts of ${customer.fullName}`}>See accounts</Link>,
                    ] }))} />
                )}
                <Pager page={page} size={SIZE} total={data.totalElements} onPage={next => { setPage(next); setName(''); }} />
              </>
            );
          }}
        </Loaded>
      </Panel>
    </Page>
  );
}

function PanSearch() {
  const navigate = useNavigate();
  const [pan, setPan] = useState('');
  const [wrong, setWrong] = useState(false);
  // Not in the address bar and not kept: a PAN is personal data
  const search = useAction((value: string) => request<CustomerDetail>(withParams('/banking/customers/search', { pan: value })));

  function submit(event: FormEvent) {
    event.preventDefault();
    const value = pan.replace(/\s/g, '').toUpperCase();
    setWrong(!PAN.test(value));
    if (PAN.test(value)) {
      search.mutate(value, { onSuccess: customer => navigate(`/customers/${customer.customerNumber}`) });
    }
  }

  return (
    <div>
      <form className="inline" onSubmit={submit} noValidate>
        <Field label="Find by PAN" error={wrong ? 'A PAN has 5 letters, 4 digits and 1 letter.' : undefined} hint="If the customer shows you their PAN card.">
          {props => <input {...props} className="mono" autoComplete="off" maxLength={14} placeholder="ABCDE1234F"
            value={pan} onChange={event => { setPan(event.target.value); setWrong(false); }} />}
        </Field>
        <button className="primary" disabled={search.isPending || pan.trim() === ''}><Search aria-hidden />{search.isPending ? 'Searching…' : 'Find customer'}</button>
      </form>
      <Fault error={search.error} />
    </div>
  );
}

export function CustomerPage() {
  const { number } = useParams();
  const session = useSession();
  const customer = useGet<CustomerDetail>(`/banking/customers/${number}`);
  const [asking, setAsking] = useState(false);
  const [revealed, setRevealed] = useState<CustomerPii | null>(null);
  const manager = hasAny(session, ['BRANCH_MANAGER']);
  const sends = hasAny(session, ['TELLER', 'BRANCH_MANAGER']);

  // Nobody should walk past an unattended screen and read it
  useEffect(() => {
    if (revealed) {
      const timer = setTimeout(() => setRevealed(null), 60_000);
      return () => clearTimeout(timer);
    }
  }, [revealed]);

  return (
    <Page title={customer.data?.fullName ?? 'Customer'} back={{ to: '/customers', name: 'All customers' }}
      intro={customer.data && <>Customer <code>{customer.data.customerNumber}</code>, {words(customer.data.branch)} branch {customer.data.vip && <Stamp of="VIP" />}</>}>
      <Loaded query={customer}>
        {data => {
          const person = revealed ?? data;
          const total = data.accounts.reduce((sum, account) => sum + account.balance, 0);
          return (
            <>
              <Panel title="Accounts" note={data.accounts.length > 1 ? `${money(total)} in ${data.accounts.length} accounts` : undefined}>
                {data.accounts.length === 0 ? <Empty icon={Wallet} title="No accounts" /> : (
                  <ul className="accounts">
                    {data.accounts.map(account => (
                      <li key={account.accountNumber}>
                        <div><span>{words(account.type)} account</span>{account.status !== 'ACTIVE' && <Stamp of={account.status} />}</div>
                        <strong>{money(account.balance)}</strong>
                        <code>{account.accountNumber}</code>
                        {sends && account.status === 'ACTIVE' &&
                          <Link className="button" to="/transfers" state={{ from: account.accountNumber }}><Send aria-hidden />Send money</Link>}
                      </li>
                    ))}
                  </ul>
                )}
              </Panel>
              <Panel title="Private details" note={manager ? undefined : 'Partly hidden to protect the customer. A branch manager can show them in full.'}
                actions={manager && (revealed
                  ? <button type="button" onClick={() => setRevealed(null)}><EyeOff aria-hidden />Hide details</button>
                  : <button type="button" onClick={() => setAsking(true)}><Eye aria-hidden />Show full details</button>)}>
                {revealed && <Message tone="warn"><p>Visible for one minute. Make sure nobody else can see your screen.</p></Message>}
                <Facts of={[
                  ['Aadhaar', <code>{person.aadhaar}</code>], ['PAN', <code>{person.pan}</code>],
                  ['Phone', <code>{person.phone}</code>], ['Email', person.email],
                ]} />
              </Panel>
            </>
          );
        }}
      </Loaded>
      {asking && (
        <ReasonDialog title="Show full details" action="Show details" max={300} done="Details are visible for one minute"
          example="Customer is at the counter and wants to check their phone number"
          explain="You will see the full Aadhaar, PAN and phone number for one minute. The security team can see that you did, and why."
          onSubmit={reason => post<CustomerPii>(`/banking/customers/${number}/pii-access`, { reason }).then(setRevealed)}
          onClose={() => setAsking(false)} />
      )}
    </Page>
  );
}
