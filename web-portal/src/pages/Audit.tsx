import { Search, SearchX, ShieldCheck, X } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { request, useAction, useGet, withParams } from '../api';
import { hasAny, useSession } from '../auth';
import { count, daysAgo, endOfDay, many, nameOf, startOfDay, time, today, words } from '../format';
import { ACTIONS, didWhat } from '../plain';
import type { AuditEntry, ChainReport, Page as PageOf } from '../types';
import { Choice, CopyButton, Empty, Facts, Fault, Field, Loaded, Message, More, Page, Pager, Panel, Person, Stamp } from '../ui';

const SIZE = 25;
const NO_FILTER = { actor: '', action: '', outcome: '', resourceId: '', from: '', to: '' };
type Filter = typeof NO_FILTER;
const NAMES: Record<keyof Filter, string> = { actor: 'Employee', action: 'What', outcome: 'Result', resourceId: 'Record', from: 'From', to: 'Until' };
const GROUPS = [...new Set(Object.values(ACTIONS).map(action => action.group))];

const PERIODS = { ALL: ['Any time', () => ['', '']], TODAY: ['Today', () => [today(), today()]], WEEK: ['Last 7 days', () => [daysAgo(6), today()]],
  MONTH: ['Last 30 days', () => [daysAgo(29), today()]], OTHER: ['Choose dates', () => ['', '']] } as const;
type Period = keyof typeof PERIODS;

export function AuditPage() {
  const [form, setForm] = useState<Filter>(NO_FILTER);
  const [filter, setFilter] = useState<Filter>(NO_FILTER);
  const [period, setPeriod] = useState<Period>('ALL');
  const [page, setPage] = useState(0);
  const logs = useGet<PageOf<AuditEntry>>(withParams('/audit/logs',
    { ...filter, from: startOfDay(filter.from), to: endOfDay(filter.to), page, size: SIZE }));
  const set = (values: Partial<Filter>) => setForm({ ...form, ...values });

  function search(next: Filter) {
    setForm(next);
    setFilter({ ...next, actor: next.actor.trim().toLowerCase(), resourceId: next.resourceId.trim() });
    setPage(0);
  }
  function choose(next: Period) {
    const [from, to] = PERIODS[next][1]();
    setPeriod(next);
    set({ from, to });
  }
  function without(name: keyof Filter) {
    if (name === 'from' || name === 'to') {
      setPeriod('OTHER');
    }
    search({ ...filter, [name]: '' });
  }
  const used = (Object.keys(NAMES) as (keyof Filter)[]).filter(name => filter[name] !== '');
  const show = (name: keyof Filter) => name === 'action' ? didWhat(filter.action) : name === 'outcome' ? (filter.outcome === 'DENIED' ? 'Refused' : 'Done') : filter[name];

  return (
    <Page title="Activity log" intro="Who did what, and when. Nobody can change this log without being noticed."
      guide={[
        'Fill in only what you know, for example an employee and "Last 7 days". Then press Search.',
        'Click an entry to see everything about it.',
        'Every entry contains a fingerprint of the one before it. The line on the left shows that they fit together, so a changed or deleted entry is always found. Reading this log is recorded too.',
      ]}>
      {hasAny(useSession(), ['AUDITOR', 'ADMIN']) && <Verify />}
      <Panel title="Find something">
        <form className="filters" onSubmit={(event: FormEvent) => { event.preventDefault(); search(form); }}>
          <Field label="Employee">{props => <input {...props} placeholder="ravi.teller" autoComplete="off" value={form.actor} onChange={e => set({ actor: e.target.value })} />}</Field>
          <Field label="What happened">
            {props => (
              <select {...props} value={form.action} onChange={e => set({ action: e.target.value })}>
                <option value="">Anything</option>
                {GROUPS.map(group => (
                  <optgroup key={group} label={group}>
                    {Object.entries(ACTIONS).filter(([, action]) => action.group === group).map(([code, { did }]) =>
                      <option key={code} value={code}>{did.charAt(0).toUpperCase() + did.slice(1)}</option>)}
                  </optgroup>
                ))}
              </select>
            )}
          </Field>
          <Field label="Customer or record">{props => <input {...props} placeholder="C1001" autoComplete="off" value={form.resourceId} onChange={e => set({ resourceId: e.target.value })} />}</Field>
          <Field label="Result">
            {props => (
              <select {...props} value={form.outcome} onChange={e => set({ outcome: e.target.value })}>
                <option value="">Any</option><option value="SUCCESS">Done</option><option value="DENIED">Refused</option>
              </select>
            )}
          </Field>
          <div className="wide"><Choice label="Period" value={period} onChange={choose} options={Object.entries(PERIODS).map(([key, [name]]) => [key as Period, name] as const)} /></div>
          {period === 'OTHER' && (
            <>
              <Field label="From">{props => <input {...props} type="date" max={form.to || today()} value={form.from} onChange={e => set({ from: e.target.value })} />}</Field>
              <Field label="Until">{props => <input {...props} type="date" min={form.from} max={today()} value={form.to} onChange={e => set({ to: e.target.value })} />}</Field>
            </>
          )}
          <div className="wide"><button className="primary"><Search aria-hidden />Search</button></div>
        </form>
      </Panel>
      <Panel>
        {used.length > 0 && (
          <div className="chips" aria-label="Active filters" role="group">
            {used.map(name => (
              <button key={name} type="button" onClick={() => without(name)} aria-label={`Remove filter ${NAMES[name]}: ${show(name)}`}>
                {NAMES[name]}: <strong>{show(name)}</strong><X aria-hidden /></button>
            ))}
            <button type="button" className="quiet" onClick={() => { setPeriod('ALL'); search(NO_FILTER); }}>Clear all</button>
          </div>
        )}
        <Loaded query={logs} empty={{ when: data => data.content.length === 0, show: <Empty icon={SearchX} title="No entries match">Remove a filter, or choose a longer period.</Empty> }}>
          {data => (
            <>
              <p className="note">{many(data.totalElements, 'entry', 'entries')}, newest first. Indian time.</p>
              <Chain entries={data.content} />
              <Pager page={page} size={SIZE} total={data.totalElements} onPage={setPage} />
            </>
          )}
        </Loaded>
      </Panel>
    </Page>
  );
}

/** Draws a link between two entries only if the newer one really contains the hash of the older one. */
export function Chain({ entries }: { entries: AuditEntry[] }) {
  const [open, setOpen] = useState<number | null>(null);
  return (
    <ol className="chain">
      {entries.map((entry, i) => {
        const older = entries[i + 1];
        const linked = older !== undefined && entry.previousHash === older.hash;
        return (
          <li key={entry.sequence} className={linked ? 'linked' : undefined}>
            <button type="button" className="entry" aria-expanded={open === entry.sequence}
              onClick={() => setOpen(open === entry.sequence ? null : entry.sequence)}>
              <span className="when">{time(entry.occurredAt)}</span>
              <span className="what">
                <Person name={entry.actor} />
                <span>{didWhat(entry.action)}{target(entry) && <> <code>{target(entry)}</code></>}</span>
              </span>
              <Stamp of={entry.outcome} />
            </button>
            {open === entry.sequence && <EntryDetails entry={entry} />}
          </li>
        );
      })}
    </ol>
  );
}

/** What it was done to. Nothing if the sentence already says it. */
function target({ resourceId, actor }: AuditEntry) {
  return !resourceId || ['*', 'live', actor].includes(resourceId) ? null : /^\d+$/.test(resourceId) ? `#${resourceId}` : resourceId;
}

function EntryDetails({ entry }: { entry: AuditEntry }) {
  const more = Object.entries(entry.details ?? {}).map(([name, value]): [string, string] =>
    [nameOf(name), typeof value === 'object' ? JSON.stringify(value) : String(value)]);
  return (
    <div className="entry-details">
      <Facts of={[['Branch', entry.branch && words(entry.branch)], ['Computer address', entry.clientIp && <code>{entry.clientIp}</code>], ...more]} />
      <More title="Technical details">
        <Facts of={[
          ['Entry number', String(entry.sequence)], ['Action code', <code>{entry.action}</code>], ['Service', entry.source],
          ['Correlation ID', entry.correlationId && <code>{entry.correlationId}</code>],
          ['Fingerprint', <code>{entry.hash}</code>], ['Fingerprint before', <code>{entry.previousHash}</code>],
        ]} />
      </More>
    </div>
  );
}

const PROBLEMS: Record<string, string> = {
  ENTRY_MODIFIED: 'was changed after it was written',
  ENTRY_MISSING: 'is missing: it was deleted',
  CHAIN_BROKEN: "doesn't continue from the entry before it",
  HEAD_MISMATCH: 'is not the recorded end of the log: entries were removed or added at the end',
  CHECKPOINT_MISMATCH: "doesn't match your checkpoint: the log was rewritten",
};

function Verify() {
  const [checkpoint, setCheckpoint] = useState('');
  const [invalid, setInvalid] = useState(false);
  const verify = useAction((params: Record<string, string>) => request<ChainReport>(withParams('/audit/verify', params)));
  const report = verify.data;

  function submit(event: FormEvent) {
    event.preventDefault();
    const text = checkpoint.trim();
    const parts = /^(\d+):([0-9a-f]{64})$/.exec(text);
    setInvalid(text !== '' && !parts);
    if (text === '' || parts) {
      verify.mutate(parts ? { checkpointSequence: parts[1], checkpointHash: parts[2] } : {});
    }
  }

  return (
    <Panel className="verify">
      <form onSubmit={submit}>
        <div className="verify-head">
          <ShieldCheck aria-hidden />
          <div><h2>Has anyone changed this log?</h2><p className="note">One click checks every entry since the first day.</p></div>
          <button className="primary" disabled={verify.isPending}>{verify.isPending ? 'Checking…' : 'Check the log'}</button>
        </div>
        <More title="I have a checkpoint from an earlier check">
          <Field label="Checkpoint" hint="A number, a colon and 64 characters. With it, the check also notices if someone rewrote the whole log."
            error={invalid ? 'This is not a complete checkpoint. Copy it exactly as it was shown: a number, a colon and 64 characters.' : undefined}>
            {props => <input {...props} className="mono" autoComplete="off" value={checkpoint} onChange={e => { setCheckpoint(e.target.value); setInvalid(false); }} />}
          </Field>
        </More>
      </form>
      <Fault error={verify.error} />
      {report && (report.valid ? (
        <Message tone="good" role="status">
          <p><strong>Nobody changed the log.</strong> All {count(report.entriesChecked)} entries are unchanged.</p>
          <p className="small">Save this checkpoint outside the bank's systems, and use it for your next check:</p>
          <p className="checkpoint"><code>{report.headSequence}:{report.headHash}</code><CopyButton text={`${report.headSequence}:${report.headHash}`} name="Checkpoint" /></p>
        </Message>
      ) : (
        <Message tone="bad" role="status">
          <p><strong>Someone changed the log.</strong> Entry {report.brokenAtSequence ?? ''} {PROBLEMS[report.problem ?? ''] ?? 'has a problem'}.</p>
          <p className="small">Tell the security team now, and don't change anything in the database.</p>
        </Message>
      ))}
    </Panel>
  );
}
