import { Fragment, useState, type FormEvent } from 'react';
import { request, useAction, useGet, withParams } from '../api';
import { hasAny, useSession } from '../auth';
import { endOfDay, startOfDay, time, words } from '../format';
import type { AuditEntry, ChainReport, Page as PageOf } from '../types';
import { Fault, Field, Loaded, Page, Pager, Panel, Stamp } from '../ui';

const SIZE = 25;
const NO_FILTER = { actor: '', action: '', outcome: '', resourceId: '', from: '', to: '' };

export function AuditPage() {
  const [form, setForm] = useState(NO_FILTER);
  const [filter, setFilter] = useState(NO_FILTER);
  const [page, setPage] = useState(0);
  const logs = useGet<PageOf<AuditEntry>>(withParams('/audit/logs',
    { ...filter, from: startOfDay(filter.from), to: endOfDay(filter.to), page, size: SIZE }));
  const set = (values: Partial<typeof NO_FILTER>) => setForm({ ...form, ...values });

  function submit(event: FormEvent) {
    event.preventDefault();
    setPage(0);
    setFilter({ ...form, actor: form.actor.trim(), resourceId: form.resourceId.trim(),
      action: form.action.trim().toUpperCase().replaceAll(' ', '_') });
  }

  return (
    <Page title="Audit log" intro="Each entry is locked to the one before it by its hash. Reading the log is recorded too.">
      {hasAny(useSession(), ['AUDITOR', 'ADMIN']) && <Verify />}
      <form className="inline filters" onSubmit={submit}>
        <Field label="Employee">{props => <input {...props} placeholder="ravi.teller" value={form.actor} onChange={e => set({ actor: e.target.value })} />}</Field>
        <Field label="Action">{props => <input {...props} placeholder="View customer" value={form.action} onChange={e => set({ action: e.target.value })} />}</Field>
        <Field label="Record ID">{props => <input {...props} placeholder="C1001" value={form.resourceId} onChange={e => set({ resourceId: e.target.value })} />}</Field>
        <Field label="Outcome">
          {props => (
            <select {...props} value={form.outcome} onChange={e => set({ outcome: e.target.value })}>
              <option value="">Any</option><option value="SUCCESS">Success</option><option value="DENIED">Denied</option>
            </select>
          )}
        </Field>
        <Field label="From">{props => <input {...props} type="date" value={form.from} onChange={e => set({ from: e.target.value })} />}</Field>
        <Field label="Until">{props => <input {...props} type="date" value={form.to} onChange={e => set({ to: e.target.value })} />}</Field>
        <button className="primary">Search</button>
      </form>
      <Panel>
        <Loaded query={logs} empty={{ when: data => data.content.length === 0, text: 'No entries match. Try fewer filters.' }}>
          {data => (
            <>
              <p className="note">{data.totalElements.toLocaleString('en-IN')} entries, newest first. Indian time.</p>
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
                <strong>{entry.actor}</strong> {words(entry.action)}
                {entry.resourceId && entry.resourceId !== '*' && <> <code>{entry.resourceId}</code></>}
              </span>
              <Stamp of={entry.outcome} />
              <code className="hash">{entry.hash.slice(0, 8)}</code>
            </button>
            {open === entry.sequence && <EntryDetails entry={entry} />}
          </li>
        );
      })}
    </ol>
  );
}

function EntryDetails({ entry }: { entry: AuditEntry }) {
  const facts: [string, string | null][] = [
    ['Entry', String(entry.sequence)], ['Service', entry.source], ['Branch', entry.branch && words(entry.branch)],
    ['Address', entry.clientIp], ['Correlation ID', entry.correlationId],
    ['Hash', entry.hash], ['Hash of the entry before', entry.previousHash],
  ];
  return (
    <dl className="facts">
      {facts.filter(([, value]) => value).map(([name, value]) => (
        <Fragment key={name}><dt>{name}</dt><dd><code>{value}</code></dd></Fragment>
      ))}
      {entry.details && Object.entries(entry.details).map(([name, value]) => (
        <Fragment key={name}>
          <dt>{words(name.replace(/([A-Z])/g, '_$1').toUpperCase())}</dt>
          <dd>{typeof value === 'object' ? JSON.stringify(value) : String(value)}</dd>
        </Fragment>
      ))}
    </dl>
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
    <Panel title="Has anyone tampered with the log?">
      <form className="inline" onSubmit={submit}>
        <Field label="Checkpoint from an earlier check (optional)">
          {props => <input {...props} className="mono wide" autoComplete="off" value={checkpoint} onChange={e => setCheckpoint(e.target.value)} />}
        </Field>
        <button className="primary" disabled={verify.isPending}>{verify.isPending ? 'Checking…' : 'Check every entry'}</button>
      </form>
      {invalid && <p className="fault" role="alert">A checkpoint is a number, a colon and 64 characters. Copy it exactly as it was shown.</p>}
      <Fault error={verify.error} />
      {report && (
        <div className={report.valid ? 'result' : 'result bad'} role="status">
          <span className={`stamp ${report.valid ? 'good' : 'bad'}`}>{report.valid ? 'Intact' : 'Tampered'}</span>
          <div>
            <p>{report.valid
              ? `All ${report.entriesChecked.toLocaleString('en-IN')} entries are unchanged.`
              : `Entry ${report.brokenAtSequence ?? ''} ${PROBLEMS[report.problem ?? ''] ?? 'has a problem'}.`}</p>
            {report.valid && (
              <p className="small">Keep this checkpoint outside the bank's systems. With it, your next check also notices
                if someone rewrites the whole log:<br /><code>{report.headSequence}:{report.headHash}</code></p>
            )}
          </div>
        </div>
      )}
    </Panel>
  );
}
