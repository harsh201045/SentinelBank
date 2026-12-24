import { useState, type FormEvent } from 'react';
import { ApiError, post, useGet, useSend } from '../api';
import { hasAny, useSession } from '../auth';
import { money, time } from '../format';
import type { Transfer } from '../types';
import { Fault, Field, Loaded, Page, Panel, ReasonDialog, Stamp, Table } from '../ui';

export function TransfersPage() {
  const manager = hasAny(useSession(), ['BRANCH_MANAGER']);
  return (
    <Page title="Transfers" intro="Above ₹2,00,000, a branch manager other than you has to approve.">
      {manager && <PendingTransfers />}
      <NewTransfer />
    </Page>
  );
}

const EMPTY = { fromAccount: '', toAccount: '', amount: '', note: '' };

function NewTransfer() {
  const [form, setForm] = useState(EMPTY);
  // The same key means "the same transfer". If the connection breaks and the employee
  // clicks again, the bank doesn't move the money twice.
  const [key, setKey] = useState(() => crypto.randomUUID());
  const transfer = useSend(() => post<Transfer>('/banking/transfers',
    { ...form, amount: Number(form.amount), note: form.note || undefined }, { 'Idempotency-Key': key }));

  function change(values: Partial<typeof EMPTY>) {
    setForm({ ...form, ...values });
    setKey(crypto.randomUUID()); // other details, so another transfer
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    transfer.mutate(undefined, {
      onSuccess: () => change(EMPTY),
      onError: error => {
        // A clear "no" is final. After a lost connection nobody knows, so the key stays
        if (error instanceof ApiError && error.status >= 400 && error.status < 500) {
          setKey(crypto.randomUUID());
        }
      },
    });
  }

  const account = { className: 'mono', required: true, pattern: 'SB[0-9]{8}', title: 'SB and 8 digits', placeholder: 'SB10010001' };
  return (
    <Panel title="New transfer">
      <form className="form" onSubmit={submit}>
        <div className="pair">
          <Field label="From account">
            {props => <input {...props} {...account} value={form.fromAccount}
              onChange={event => change({ fromAccount: event.target.value.toUpperCase() })} />}
          </Field>
          <Field label="To account">
            {props => <input {...props} {...account} value={form.toAccount}
              onChange={event => change({ toAccount: event.target.value.toUpperCase() })} />}
          </Field>
        </div>
        <div className="pair">
          <Field label="Amount in rupees" hint={Number(form.amount) > 0 ? money(Number(form.amount)) : undefined}>
            {props => <input {...props} type="number" required min="0.01" max="9999999999999" step="0.01" inputMode="decimal"
              value={form.amount} onChange={event => change({ amount: event.target.value })} />}
          </Field>
          <Field label="Note (optional)">
            {props => <input {...props} maxLength={140} value={form.note} onChange={event => change({ note: event.target.value })} />}
          </Field>
        </div>
        <Fault error={transfer.error} />
        <button className="primary" disabled={transfer.isPending}>Transfer money</button>
      </form>
      {transfer.data && (
        <div className="result" role="status">
          <Stamp of={transfer.data.status} />
          <p>
            {money(transfer.data.amount)} from <code>{transfer.data.fromAccount}</code> to <code>{transfer.data.toAccount}</code>.
            {transfer.data.status === 'PENDING_APPROVAL' && ' The money moves when a branch manager approves.'}
            <br /><span className="small">Reference <code>{transfer.data.reference}</code></span>
          </p>
        </div>
      )}
    </Panel>
  );
}

function PendingTransfers() {
  const session = useSession();
  const pending = useGet<Transfer[]>('/banking/transfers/pending');
  const approve = useSend((reference: string) => post<Transfer>(`/banking/transfers/${reference}/approve`));
  const reject = useSend(({ reference, reason }: { reference: string; reason: string }) =>
    post<Transfer>(`/banking/transfers/${reference}/reject`, { reason }));
  const [rejecting, setRejecting] = useState<Transfer | null>(null);

  return (
    <Panel title="Waiting for approval">
      <Loaded query={pending} empty={{ when: list => list.length === 0, text: 'No transfers are waiting.' }}>
        {list => (
          <Table label="Waiting transfers" head={['Started', 'By', 'From', 'To', <span className="num">Amount</span>, 'Note', '']}>
            {list.map(transfer => (
              <tr key={transfer.reference}>
                <td>{time(transfer.createdAt)}</td>
                <td>{transfer.initiatedBy}</td>
                <td><code>{transfer.fromAccount}</code></td>
                <td><code>{transfer.toAccount}</code></td>
                <td className="num">{money(transfer.amount)}</td>
                <td>{transfer.note}</td>
                <td>
                  {transfer.initiatedBy === session.username
                    ? <span className="small">Yours: someone else decides</span>
                    : <div className="actions">
                        <button className="primary" disabled={approve.isPending} onClick={() => approve.mutate(transfer.reference)}>Approve</button>
                        <button onClick={() => setRejecting(transfer)}>Reject</button>
                      </div>}
                </td>
              </tr>
            ))}
          </Table>
        )}
      </Loaded>
      <Fault error={approve.error} />
      {rejecting && (
        <ReasonDialog title="Reject transfer" action="Reject transfer" danger max={300}
          explain={`${money(rejecting.amount)} from ${rejecting.fromAccount} to ${rejecting.toAccount}, started by ${rejecting.initiatedBy}.`}
          onSubmit={reason => reject.mutateAsync({ reference: rejecting.reference, reason })}
          onClose={() => setRejecting(null)} />
      )}
    </Panel>
  );
}
