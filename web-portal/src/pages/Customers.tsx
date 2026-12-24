import { useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { post, request, useAction, useGet, withParams } from '../api';
import { hasAny, useSession } from '../auth';
import { money, words } from '../format';
import type { CustomerDetail, CustomerPii, CustomerSummary, Page as PageOf } from '../types';
import { Fault, Field, Loaded, Page, Pager, Panel, ReasonDialog, Stamp, Table } from '../ui';

const SIZE = 20;

export function CustomersPage() {
  const [page, setPage] = useState(0);
  const customers = useGet<PageOf<CustomerSummary>>(withParams('/banking/customers', { page, size: SIZE }));
  return (
    <Page title="Customers" intro="Customers of your branch. Every list and every customer you open is recorded.">
      <PanSearch />
      <Panel>
        <Loaded query={customers} empty={{ when: data => data.totalElements === 0, text: 'Your branch has no customers.' }}>
          {data => (
            <>
              <Table label="Customers" head={['Number', 'Name', 'PAN', 'Branch', '']}>
                {data.content.map(customer => (
                  <tr key={customer.customerNumber}>
                    <td><code>{customer.customerNumber}</code></td>
                    <td><Link to={`/customers/${customer.customerNumber}`}>{customer.fullName}</Link></td>
                    <td><code>{customer.pan}</code></td>
                    <td>{words(customer.branch)}</td>
                    <td>{customer.vip && <Stamp of="VIP" />}</td>
                  </tr>
                ))}
              </Table>
              <Pager page={page} size={SIZE} total={data.totalElements} onPage={setPage} />
            </>
          )}
        </Loaded>
      </Panel>
    </Page>
  );
}

function PanSearch() {
  const navigate = useNavigate();
  const [pan, setPan] = useState('');
  // Not in the address bar and not kept: a PAN is personal data
  const search = useAction((value: string) => request<CustomerDetail>(withParams('/banking/customers/search', { pan: value })));

  function submit(event: FormEvent) {
    event.preventDefault();
    search.mutate(pan.trim().toUpperCase(), { onSuccess: customer => navigate(`/customers/${customer.customerNumber}`) });
  }

  return (
    <form className="inline" onSubmit={submit}>
      <Field label="Find by PAN">
        {props => <input {...props} className="mono" required autoComplete="off" maxLength={10} placeholder="ABCDE1234F"
          value={pan} onChange={event => setPan(event.target.value)} />}
      </Field>
      <button disabled={search.isPending}>Find customer</button>
      <Fault error={search.error} />
    </form>
  );
}

export function CustomerPage() {
  const { number } = useParams();
  const session = useSession();
  const customer = useGet<CustomerDetail>(`/banking/customers/${number}`);
  const [asking, setAsking] = useState(false);
  const [revealed, setRevealed] = useState<CustomerPii | null>(null);

  // Nobody should walk past an unattended screen and read it
  useEffect(() => {
    if (revealed) {
      const timer = setTimeout(() => setRevealed(null), 60_000);
      return () => clearTimeout(timer);
    }
  }, [revealed]);

  return (
    <Page title={customer.data?.fullName ?? 'Customer'} intro={<Link to="/customers">All customers</Link>}
      actions={hasAny(session, ['BRANCH_MANAGER']) && customer.data && (revealed
        ? <button type="button" onClick={() => setRevealed(null)}>Hide personal data</button>
        : <button type="button" onClick={() => setAsking(true)}>Show unmasked data</button>)}>
      <Loaded query={customer}>
        {data => {
          const person = revealed ?? data;
          return (
            <>
              <Panel title="Personal data" note={revealed ? 'Unmasked. Hides itself after one minute.' : undefined}>
                <dl className="facts">
                  <dt>Customer number</dt><dd><code>{data.customerNumber}</code> {data.vip && <Stamp of="VIP" />}</dd>
                  <dt>Branch</dt><dd>{words(data.branch)}</dd>
                  <dt>Aadhaar</dt><dd><code>{person.aadhaar}</code></dd>
                  <dt>PAN</dt><dd><code>{person.pan}</code></dd>
                  <dt>Phone</dt><dd><code>{person.phone}</code></dd>
                  <dt>Email</dt><dd>{person.email}</dd>
                </dl>
              </Panel>
              <Panel title="Accounts">
                <Table label="Accounts" head={['Account', 'Type', 'Status', <span className="num">Balance</span>]}>
                  {data.accounts.map(account => (
                    <tr key={account.accountNumber}>
                      <td><code>{account.accountNumber}</code></td>
                      <td>{words(account.type)}</td>
                      <td><Stamp of={account.status} /></td>
                      <td className="num">{money(account.balance)}</td>
                    </tr>
                  ))}
                </Table>
              </Panel>
            </>
          );
        }}
      </Loaded>
      {asking && (
        <ReasonDialog title="Show unmasked data" action="Show data" max={300}
          explain="You will see the full Aadhaar, PAN and phone number for one minute. The security team can see that you did."
          onSubmit={reason => post<CustomerPii>(`/banking/customers/${number}/pii-access`, { reason }).then(setRevealed)}
          onClose={() => setAsking(false)} />
      )}
    </Page>
  );
}
