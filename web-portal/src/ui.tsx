import { Component, useEffect, useId, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { ApiError } from './api';
import { words } from './format';

export function Page({ title, intro, actions, children }:
    { title: string; intro?: ReactNode; actions?: ReactNode; children: ReactNode }) {
  useEffect(() => {
    document.title = `${title} · SentinelBank`;
  }, [title]);
  return (
    <>
      <header className="page-head">
        <div>
          <h1>{title}</h1>
          {intro && <p className="intro">{intro}</p>}
        </div>
        {actions && <div className="actions">{actions}</div>}
      </header>
      {children}
    </>
  );
}

/** If a page breaks, the menu still works. Give it a new key per address, so the next page starts fresh. */
export class PageErrors extends Component<{ children: ReactNode }, { broken: boolean }> {
  state = { broken: false };
  static getDerivedStateFromError() {
    return { broken: true };
  }
  render() {
    return this.state.broken ? (
      <div className="notice">
        <h1>This page can't be shown</h1>
        <p>The server sent something unexpected. Reload the page, or tell IT which page this is.</p>
        <button className="primary" onClick={() => window.location.reload()}>Reload</button>
      </div>
    ) : this.props.children;
  }
}

export function Panel({ title, note, children }: { title?: string; note?: ReactNode; children: ReactNode }) {
  return (
    <section className="panel">
      {title && <h2>{title}</h2>}
      {note && <p className="note">{note}</p>}
      {children}
    </section>
  );
}

const TONES: Record<string, string> = {
  CRITICAL: 'bad', HIGH: 'warn', BLOCKED: 'bad', DENIED: 'bad', REJECTED: 'bad', CONFIRMED_THREAT: 'bad', REVOKE: 'bad',
  FAILURE: 'bad', MEDIUM: 'plain', PENDING: 'warn', PENDING_APPROVAL: 'warn', OPEN: 'warn', FROZEN: 'warn', VIP: 'ink',
  APPROVED: 'good', COMPLETED: 'good', SUCCESS: 'good', ACTIVE: 'good', KEEP: 'good',
};

/** Every state looks like a rubber stamp. The word carries the meaning, the color only helps. */
export function Stamp({ of }: { of: string }) {
  return <span className={`stamp ${TONES[of] ?? 'plain'}`}>{words(of)}</span>;
}

export function Fault({ error, retry }: { error: Error | null; retry?: () => void }) {
  if (!error) {
    return null;
  }
  return (
    <div className="fault" role="alert">
      <p>{error.message}</p>
      {error instanceof ApiError && error.correlationId && (
        <p className="small">Reference for support: <code>{error.correlationId}</code></p>
      )}
      {retry && <button type="button" onClick={retry}>Try again</button>}
    </div>
  );
}

/** Shows a request that is loading, has failed, found nothing, or has data. */
export function Loaded<T>({ query, empty, children }: {
  query: { data?: T; error: Error | null; refetch: () => unknown };
  empty?: { when: (data: T) => boolean; text: ReactNode };
  children: (data: T) => ReactNode;
}) {
  if (query.error) {
    return <Fault error={query.error} retry={() => void query.refetch()} />;
  }
  if (query.data === undefined) {
    return <p className="note" role="status">Loading…</p>;
  }
  if (empty?.when(query.data)) {
    return <p className="empty">{empty.text}</p>;
  }
  return children(query.data);
}

export function Table({ head, children, label }: { head: ReactNode[]; children: ReactNode; label: string }) {
  return (
    <div className="scroll" tabIndex={0} role="region" aria-label={label}>
      <table>
        <thead><tr>{head.map((cell, i) => <th key={i} scope="col">{cell}</th>)}</tr></thead>
        <tbody>{children}</tbody>
      </table>
    </div>
  );
}

export function Field({ label, hint, children }:
    { label: string; hint?: string; children: (props: { id: string; 'aria-describedby'?: string }) => ReactNode }) {
  const id = useId();
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      {children({ id, ...(hint && { 'aria-describedby': id + '-hint' }) })}
      {hint && <p id={id + '-hint'} className="small">{hint}</p>}
    </div>
  );
}

export function Pager({ page, size, total, onPage }:
    { page: number; size: number; total: number; onPage: (page: number) => void }) {
  const pages = Math.max(1, Math.ceil(total / size));
  if (pages === 1) {
    return null;
  }
  return (
    <nav className="pager" aria-label="Pages">
      <button type="button" disabled={page === 0} onClick={() => onPage(page - 1)}>Previous</button>
      <span>Page {page + 1} of {pages}</span>
      <button type="button" disabled={page + 1 >= pages} onClick={() => onPage(page + 1)}>Next</button>
    </nav>
  );
}

/** Sensitive actions need a written reason. It ends up in the audit log. */
export function ReasonDialog({ title, explain, action, danger, max = 500, onSubmit, onClose, children }: {
  title: string; explain: ReactNode; action: string; danger?: boolean; max?: number;
  onSubmit: (reason: string) => Promise<unknown>; onClose: () => void; children?: ReactNode;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [reason, setReason] = useState('');
  const [error, setError] = useState<Error | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    const element = dialog.current!;
    if (!element.open) {
      element.showModal();
    }
  }, []);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await onSubmit(reason.trim());
      onClose();
    } catch (e) {
      setError(e as Error);
      setBusy(false);
    }
  }

  return (
    <dialog ref={dialog} onClose={onClose} aria-label={title}>
      <form onSubmit={submit}>
        <h2>{title}</h2>
        <p>{explain}</p>
        {children}
        <Field label="Reason" hint="At least 10 characters. It is kept in the audit log.">
          {props => (
            <textarea {...props} rows={3} required maxLength={max} value={reason} autoFocus
              onChange={event => setReason(event.target.value)} />
          )}
        </Field>
        <Fault error={error} />
        <div className="actions">
          <button className={danger ? 'danger' : 'primary'} disabled={busy || reason.trim().length < 10}>{action}</button>
          <button type="button" onClick={onClose}>Cancel</button>
        </div>
      </form>
    </dialog>
  );
}

/** Text written by the AI. Shown as plain text, never as HTML, and always marked as such. */
export function AiText({ children }: { children: string }) {
  return (
    <div className="ai">
      <p className="ai-text">{children}</p>
      <p className="small">Written by AI. Check it against the evidence before you decide.</p>
    </div>
  );
}
