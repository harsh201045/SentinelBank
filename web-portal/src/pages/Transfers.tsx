import { ArrowDown, ArrowRight, Check, Pencil, Plus, RefreshCw, Search, Send, X } from 'lucide-react';
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { useLocation } from 'react-router';
import { ApiError, post, request, useAction, useGet, useSend } from '../api';
import { hasAny, useSession } from '../auth';
import { ago, amountInWords, many, money, time } from '../format';
import { Rosette } from '../Rosette';
import type { Transfer } from '../types';
import {
  ConfirmDialog, CopyButton, Empty, Facts, Fault, Field, Loaded, Message, Page, Panel, Person, ReasonDialog, Stamp,
} from '../ui';

const APPROVAL_LIMIT = 200_000;

export function TransfersPage() {
  const manager = hasAny(useSession(), ['BRANCH_MANAGER']);
  return (
    <Page title="Transfers" intro="Send money from an account of your branch to any account of the bank."
      guide={[
        'Enter both account numbers and the amount. You find account numbers on the page of the customer.',
        'Check the summary. Nothing is sent until you confirm.',
        `Up to ${money(APPROVAL_LIMIT)}, the money moves immediately. Above that, a branch manager has to approve it first. Nobody can approve their own transfer.`,
      ]}>
      {manager && <PendingTransfers />}
      <div className="columns">
        <NewTransfer />
        <TrackTransfer />
      </div>
    </Page>
  );
}

const EMPTY = { fromAccount: '', toAccount: '', amount: '', note: '' };
const STEPS = ['Enter details', 'Check', 'Done'];

function NewTransfer() {
  const location = useLocation();
  const [form, setForm] = useState(() => ({ ...EMPTY, fromAccount: (location.state as { from?: string } | null)?.from ?? '' }));
  const [checking, setChecking] = useState(false);
  // The same key means "the same transfer". If the connection breaks and the employee
  // clicks again, the bank doesn't move the money twice.
  const [key, setKey] = useState(() => crypto.randomUUID());
  const transfer = useSend(() => post<Transfer>('/banking/transfers',
    { ...form, amount: Number(form.amount), note: form.note.trim() || undefined }, { 'Idempotency-Key': key }));
  const heading = useRef<HTMLHeadingElement>(null);
  const step = transfer.data ? 2 : checking ? 1 : 0;
  const lastStep = useRef(step);
  const amount = Number(form.amount);
  const same = form.fromAccount !== '' && form.fromAccount === form.toAccount;

  // Keyboard and screen reader users continue where the next step begins
  useEffect(() => {
    if (lastStep.current !== step) {
      lastStep.current = step;
      heading.current?.focus();
    }
  }, [step]);

  function change(values: Partial<typeof EMPTY>) {
    setForm({ ...form, ...values });
    setKey(crypto.randomUUID()); // other details, so another transfer
  }

  function check(event: FormEvent) {
    event.preventDefault();
    if (!same) {
      transfer.reset();
      setChecking(true);
    }
  }

  function sendMoney() {
    transfer.mutate(undefined, {
      onError: error => {
        // A clear "no" is final. After a lost connection nobody knows, so the key stays
        if (error instanceof ApiError && error.status >= 400 && error.status < 500) {
          setKey(crypto.randomUUID());
        }
      },
    });
  }

  function another() {
    transfer.reset();
    setChecking(false);
    change(EMPTY);
  }

  const account = { className: 'mono', required: true, pattern: 'SB[0-9]{8}', title: 'SB and 8 digits', placeholder: 'SB10010001', autoComplete: 'off', maxLength: 10 };
  const clean = (value: string) => value.replace(/\s/g, '').toUpperCase();
  return (
    <Panel className="transfer">
      <ol className="progress" aria-label="Steps">
        {STEPS.map((name, i) => (
          <li key={name} className={i < step || step === 2 ? 'done' : undefined} aria-current={i === step ? 'step' : undefined}>
            <span>{i < step || step === 2 ? <Check aria-hidden /> : i + 1}</span>{name}
          </li>
        ))}
      </ol>
      <h2 ref={heading} tabIndex={-1}>{['Send money', 'Is everything correct?', transfer.data?.status === 'COMPLETED' ? 'The money was sent' : 'Waiting for approval'][step]}</h2>

      {step === 0 && (
        <form className="form" onSubmit={check}>
          <div className="pair">
            <Field label="From account" hint="An account of your branch">
              {props => <input {...props} {...account} value={form.fromAccount} onChange={event => change({ fromAccount: clean(event.target.value) })} />}
            </Field>
            <Field label="To account" hint="SB and 8 digits" error={same ? 'This is the same account. Enter another one.' : undefined}>
              {props => <input {...props} {...account} value={form.toAccount} onChange={event => change({ toAccount: clean(event.target.value) })} />}
            </Field>
          </div>
          <Field label="Amount in rupees" hint={amount > 0 ? <><strong>{money(amount)}</strong> {amountInWords(amount)}</> : 'For example 2500 or 2500.50'}>
            {props => <input {...props} className="amount" type="number" required min="0.01" max="9999999999999" step="0.01" inputMode="decimal"
              value={form.amount} onChange={event => change({ amount: event.target.value })} />}
          </Field>
          {amount > APPROVAL_LIMIT && (
            <Message tone="warn"><p>Above {money(APPROVAL_LIMIT)}, another person has to approve. The money moves after that.</p></Message>
          )}
          <Field label="Note (optional)" hint="Shown to whoever approves the transfer.">
            {props => <input {...props} maxLength={140} value={form.note} onChange={event => change({ note: event.target.value })} />}
          </Field>
          <button className="primary">Continue<ArrowRight aria-hidden /></button>
        </form>
      )}

      {step === 1 && (
        <>
          <Slip from={form.fromAccount} to={form.toAccount} amount={amount} note={form.note} />
          <Message tone={amount > APPROVAL_LIMIT ? 'warn' : 'info'}>
            <p>{amount > APPROVAL_LIMIT ? 'A branch manager has to approve this transfer. Until then, the money stays where it is.'
              : 'The money moves immediately after you confirm.'}</p>
          </Message>
          <Fault error={transfer.error} />
          <div className="actions">
            <button type="button" className="primary" disabled={transfer.isPending} onClick={sendMoney}>
              <Send aria-hidden />{transfer.isPending ? 'Sending…' : amount > APPROVAL_LIMIT ? 'Send for approval' : `Send ${money(amount)}`}
            </button>
            <button type="button" disabled={transfer.isPending} onClick={() => setChecking(false)}><Pencil aria-hidden />Change details</button>
          </div>
        </>
      )}

      {step === 2 && transfer.data && (
        <>
          <Slip from={transfer.data.fromAccount} to={transfer.data.toAccount} amount={transfer.data.amount} note={transfer.data.note}
            stamp={<Stamp of={transfer.data.status} />}>
            <Facts of={[['Reference', <code>{transfer.data.reference}</code>]]} />
            <CopyButton text={transfer.data.reference} name="Reference" />
          </Slip>
          {transfer.data.status === 'PENDING_APPROVAL' && (
            <Message tone="warn"><p>The money moves when a branch manager approves. Copy the reference, so you can check later under "Where is my transfer?".</p></Message>
          )}
          <button type="button" className="primary" onClick={another}><Plus aria-hidden />New transfer</button>
        </>
      )}
    </Panel>
  );
}

/** Looks like the paper slip that people know from the counter. */
function Slip({ from, to, amount, note, stamp, children }:
    { from: string; to: string; amount: number; note?: string | null; stamp?: ReactNode; children?: ReactNode }) {
  return (
    <div className="slip">
      <Rosette />
      <div className="slip-amount"><strong>{money(amount)}</strong>{stamp}<p>{amountInWords(amount)}</p></div>
      <div className="route">
        <div><span>From</span><code>{from}</code></div><ArrowDown aria-label="to" /><div><span>To</span><code>{to}</code></div>
      </div>
      {note && <p className="slip-note">"{note}"</p>}
      {children}
    </div>
  );
}

const REFERENCE = /^TRF-[0-9a-f-]{36}$/;

function TrackTransfer() {
  const [text, setText] = useState('');
  const [wrong, setWrong] = useState(false);
  const track = useAction((reference: string) => request<Transfer>(`/banking/transfers/${reference}`));

  function submit(event: FormEvent) {
    event.preventDefault();
    const reference = text.trim().replace(/^trf/i, 'TRF');
    setWrong(!REFERENCE.test(reference));
    if (REFERENCE.test(reference)) {
      track.mutate(reference);
    }
  }

  return (
    <Panel title="Where is my transfer?" note="See if it was approved or rejected.">
      <form className="form" onSubmit={submit} noValidate>
        <Field label="Reference" hint="You get it when you send money." error={wrong ? 'A reference starts with TRF- and is 40 characters long.' : undefined}>
          {props => <input {...props} className="mono" autoComplete="off" placeholder="TRF-…" value={text}
            onChange={event => { setText(event.target.value); setWrong(false); }} />}
        </Field>
        <button disabled={track.isPending || text.trim() === ''}>
          {track.data ? <RefreshCw aria-hidden /> : <Search aria-hidden />}{track.isPending ? 'Checking…' : 'Check'}
        </button>
      </form>
      <Fault error={track.error} />
      {track.data && !track.isPending && !track.error && (
        <div role="status">
          <Facts of={[
            ['State', <Stamp of={track.data.status} />], ['Amount', money(track.data.amount)],
            ['From', <code>{track.data.fromAccount}</code>], ['To', <code>{track.data.toAccount}</code>],
            ['Started', `${time(track.data.createdAt)} by ${track.data.initiatedBy}`],
            ['Decided by', track.data.reviewedBy], ['Money moved', time(track.data.completedAt)],
          ]} />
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
  const [deciding, setDeciding] = useState<{ transfer: Transfer; approve: boolean } | null>(null);
  const summary = deciding && <Slip from={deciding.transfer.fromAccount} to={deciding.transfer.toAccount} amount={deciding.transfer.amount} note={deciding.transfer.note} />;

  return (
    <Panel title="Waiting for approval" note={pending.data?.length ? `${many(pending.data.length, 'transfer')}, oldest first. The money moves when you approve.` : undefined}
      actions={<button type="button" className="quiet" onClick={() => void pending.refetch()}><RefreshCw aria-hidden />Refresh</button>}>
      <Loaded query={pending} empty={{ when: list => list.length === 0, show: <Empty title="No transfers are waiting">Large transfers of your branch appear here.</Empty> }}>
        {list => (
          <ul className="cards">
            {list.map(transfer => (
              <li key={transfer.reference}>
                <div className="card-head"><strong className="big">{money(transfer.amount)}</strong><span className="small" title={time(transfer.createdAt)}>{ago(transfer.createdAt)}</span></div>
                <p><code>{transfer.fromAccount}</code> <ArrowRight aria-label="to" /> <code>{transfer.toAccount}</code></p>
                {transfer.note && <p className="quote">"{transfer.note}"</p>}
                <Person name={transfer.initiatedBy}>started this transfer</Person>
                {transfer.initiatedBy === session.username
                  ? <Message><p>This is yours, so someone else has to decide.</p></Message>
                  : <div className="actions">
                      <button className="primary" onClick={() => setDeciding({ transfer, approve: true })}><Check aria-hidden />Approve</button>
                      <button onClick={() => setDeciding({ transfer, approve: false })}><X aria-hidden />Reject</button>
                    </div>}
              </li>
            ))}
          </ul>
        )}
      </Loaded>
      {deciding && (deciding.approve
        ? <ConfirmDialog title="Approve this transfer?" action="Approve and send" done={`${money(deciding.transfer.amount)} approved and sent`}
            explain={<>{summary}<p>Started by {deciding.transfer.initiatedBy}. The money moves immediately, and you can't take it back.</p></>}
            onConfirm={() => approve.mutateAsync(deciding.transfer.reference)} onClose={() => setDeciding(null)} />
        : <ReasonDialog title="Reject this transfer?" action="Reject transfer" danger max={300} done="Transfer rejected. No money moved"
            example="The customer didn't confirm this by phone"
            explain={<>{summary}<p>Started by {deciding.transfer.initiatedBy}. No money moves.</p></>}
            onSubmit={reason => reject.mutateAsync({ reference: deciding.transfer.reference, reason })} onClose={() => setDeciding(null)} />)}
    </Panel>
  );
}
