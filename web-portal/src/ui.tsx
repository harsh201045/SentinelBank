import {
  ArrowLeft, Ban, Check, ChevronDown, CircleAlert, CircleCheck, CircleQuestionMark, Clock, Copy, Crown, Inbox, Info, Minus,
  Sparkles, TriangleAlert, X, type LucideIcon,
} from 'lucide-react';
import {
  Component, createContext, useCallback, useContext, useEffect, useId, useMemo, useRef, useState, type FormEvent, type ReactNode,
} from 'react';
import { Link } from 'react-router';
import { ApiError } from './api';
import { words } from './format';

export function Page({ title, intro, back, guide, actions, children }: {
  title: string; intro?: ReactNode; back?: { to: string; name: string };
  /** Shown when somebody asks "How does this work?" */
  guide?: ReactNode[]; actions?: ReactNode; children: ReactNode;
}) {
  const [helping, setHelping] = useState(false);
  const id = useId();
  useEffect(() => {
    document.title = `${title} · SentinelBank`;
  }, [title]);
  return (
    <>
      <header className="page-head">
        <div>
          {back && <Link className="back" to={back.to}><ArrowLeft aria-hidden />{back.name}</Link>}
          <h1>{title}</h1>
          {intro && <p className="intro">{intro}</p>}
        </div>
        <div className="actions">
          {actions}
          {guide && (
            <button type="button" className="quiet" aria-expanded={helping} aria-controls={id} onClick={() => setHelping(!helping)}>
              <CircleQuestionMark aria-hidden />How does this work?
            </button>
          )}
        </div>
      </header>
      {guide && (
        <div id={id} hidden={!helping} className="guide">
          <ol>{guide.map((step, i) => <li key={i}>{step}</li>)}</ol>
          <button type="button" className="icon" aria-label="Close help" onClick={() => setHelping(false)}><X aria-hidden /></button>
        </div>
      )}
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
        <TriangleAlert aria-hidden />
        <h1>This page can't be shown</h1>
        <p>The server sent something unexpected. Reload the page, or tell IT which page this is.</p>
        <button className="primary" onClick={() => window.location.reload()}>Reload</button>
      </div>
    ) : this.props.children;
  }
}

export function Panel({ title, note, actions, className = '', children }:
    { title?: string; note?: ReactNode; actions?: ReactNode; className?: string; children: ReactNode }) {
  return (
    <section className={`panel ${className}`}>
      {(title || actions) && (
        <div className="panel-head">
          <div>{title && <h2>{title}</h2>}{note && <p className="note">{note}</p>}</div>
          {actions && <div className="actions">{actions}</div>}
        </div>
      )}
      {children}
    </section>
  );
}

const STATES: Record<string, { tone: string; icon: LucideIcon; says?: string }> = {
  CRITICAL: { tone: 'bad', icon: CircleAlert }, HIGH: { tone: 'warn', icon: TriangleAlert }, MEDIUM: { tone: 'plain', icon: Info },
  BLOCKED: { tone: 'bad', icon: Ban }, FROZEN: { tone: 'warn', icon: Ban }, VIP: { tone: 'ink', icon: Crown },
  DENIED: { tone: 'bad', icon: X, says: 'Refused' }, FAILURE: { tone: 'bad', icon: X, says: 'Failed' }, REJECTED: { tone: 'bad', icon: X },
  CONFIRMED_THREAT: { tone: 'bad', icon: CircleAlert, says: 'Real threat' }, FALSE_POSITIVE: { tone: 'good', icon: Check, says: 'False alarm' },
  REVOKE: { tone: 'bad', icon: X, says: 'Remove' }, KEEP: { tone: 'good', icon: Check },
  PENDING: { tone: 'warn', icon: Clock, says: 'Waiting' }, PENDING_APPROVAL: { tone: 'warn', icon: Clock, says: 'Waiting for approval' },
  OPEN: { tone: 'warn', icon: Clock }, APPROVED: { tone: 'good', icon: Check }, COMPLETED: { tone: 'good', icon: Check, says: 'Money sent' },
  SUCCESS: { tone: 'good', icon: Check, says: 'Done' }, ACTIVE: { tone: 'good', icon: Check },
};

/** The state of a thing. The word carries the meaning, the color and the icon only help. */
export function Stamp({ of, children }: { of: string; children?: ReactNode }) {
  const { tone, icon: Icon, says } = STATES[of] ?? { tone: 'plain', icon: Minus };
  return <span className={`stamp ${tone}`}><Icon aria-hidden />{children ?? says ?? words(of)}</span>;
}

/** Everybody gets the same color every time, so a list is quicker to scan. */
export function Person({ name, to, children }: { name: string; to?: string; children?: ReactNode }) {
  const system = name.startsWith('system:');
  const initials = system ? '⚙' : name.split(/[ .]/).filter(Boolean).slice(0, 2).map(part => part[0]).join('').toUpperCase();
  const color = [...name].reduce((sum, letter) => sum + letter.charCodeAt(0), 0) % 5;
  const shown = system ? 'Automatic' : name;
  return (
    <span className="person">
      <span className={`avatar c${color}`} aria-hidden>{initials}</span>
      <span>{to ? <Link to={to}>{shown}</Link> : <strong>{shown}</strong>}{children && <span className="small">{children}</span>}</span>
    </span>
  );
}

export function Fault({ error, retry }: { error: Error | null; retry?: () => void }) {
  if (!error) {
    return null;
  }
  return (
    <div className="message bad" role="alert">
      <CircleAlert aria-hidden />
      <div>
        <p>{error.message}</p>
        {error instanceof ApiError && error.correlationId && (
          <p className="small">Reference for support: <code>{error.correlationId}</code></p>
        )}
        {retry && <button type="button" onClick={retry}>Try again</button>}
      </div>
    </div>
  );
}

const MESSAGE_ICONS = { good: CircleCheck, bad: CircleAlert, warn: TriangleAlert, info: Info };

export function Message({ tone = 'info', children, action, ...rest }:
    { tone?: keyof typeof MESSAGE_ICONS; children: ReactNode; action?: ReactNode; role?: string }) {
  const Icon = MESSAGE_ICONS[tone];
  return <div className={`message ${tone}`} {...rest}><Icon aria-hidden /><div>{children}</div>{action}</div>;
}

export function Empty({ icon: Icon = Inbox, title, children }: { icon?: LucideIcon; title: string; children?: ReactNode }) {
  return <div className="empty"><Icon aria-hidden /><strong>{title}</strong>{children && <p>{children}</p>}</div>;
}

/** Shows a request that is loading, has failed, found nothing, or has data. */
export function Loaded<T>({ query, empty, children }: {
  query: { data?: T; error: Error | null; refetch: () => unknown };
  empty?: { when: (data: T) => boolean; show: ReactNode };
  children: (data: T) => ReactNode;
}) {
  if (query.error) {
    return <Fault error={query.error} retry={() => void query.refetch()} />;
  }
  if (query.data === undefined) {
    return <div className="skeleton" role="status"><span className="hidden">Loading…</span><i /><i /><i /></div>;
  }
  if (empty?.when(query.data)) {
    return empty.show;
  }
  return children(query.data);
}

type Column = string | { name: string; number?: boolean; hidden?: boolean };

/** On a phone, every row becomes a small card with the column names inside. */
export function Table({ head, rows, label }: { head: Column[]; label: string; rows: { key: string | number; cells: ReactNode[] }[] }) {
  const columns = head.map(column => (typeof column === 'string' ? { name: column, number: false, hidden: false } : column));
  return (
    <div className="scroll" tabIndex={0} role="region" aria-label={label}>
      <table>
        <thead><tr>{columns.map(({ name, number, hidden }) => (
          <th key={name} scope="col" className={number ? 'num' : undefined}>{hidden ? <span className="hidden">{name}</span> : name}</th>
        ))}</tr></thead>
        <tbody>{rows.map(({ key, cells }) => (
          <tr key={key}>{cells.map((cell, i) => (
            <td key={i} className={columns[i].number ? 'num' : undefined} data-label={columns[i].hidden ? '' : columns[i].name}>
              <div>{cell}</div>
            </td>
          ))}</tr>
        ))}</tbody>
      </table>
    </div>
  );
}

export function Facts({ of }: { of: [name: string, value: ReactNode][] }) {
  return (
    <dl className="facts">
      {of.filter(([, value]) => value !== null && value !== undefined && value !== '' && value !== false).map(([name, value]) => (
        <div key={name}><dt>{name}</dt><dd>{value}</dd></div>
      ))}
    </dl>
  );
}

export function Field({ label, hint, error, children }: {
  label: string; hint?: ReactNode; error?: string;
  children: (props: { id: string; 'aria-describedby'?: string; 'aria-invalid'?: boolean }) => ReactNode;
}) {
  const id = useId();
  const more = error ?? hint;
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      {children({ id, ...(more && { 'aria-describedby': id + '-hint' }), ...(error && { 'aria-invalid': true }) })}
      {more && <p id={id + '-hint'} className={error ? 'small wrong' : 'small'}>{more}</p>}
    </div>
  );
}

/** A few choices, all visible: quicker than opening a list. */
export function Choice<T extends string>({ label, value, options, onChange }:
    { label: string; value: T; options: readonly (readonly [T, ReactNode])[]; onChange: (value: T) => void }) {
  const name = useId();
  return (
    <fieldset className="choice">
      <legend className="hidden">{label}</legend>
      {options.map(([option, text]) => (
        <label key={option}>
          <input type="radio" name={name} checked={value === option} onChange={() => onChange(option)} /><span>{text}</span>
        </label>
      ))}
    </fieldset>
  );
}

export function More({ title, children }: { title: string; children: ReactNode }) {
  return <details className="more"><summary><ChevronDown aria-hidden />{title}</summary><div>{children}</div></details>;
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

export function CopyButton({ text, name }: { text: string; name: string }) {
  const say = useNotify();
  return (
    <button type="button" className="quiet" onClick={() => navigator.clipboard.writeText(text).then(
      () => say(`${name} copied`), () => say(`${name} couldn't be copied. Select it and press Ctrl+C.`, 'bad'))}>
      <Copy aria-hidden />Copy
    </button>
  );
}

export function Dialog({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const element = dialog.current!;
    if (!element.open) {
      element.showModal();
    }
  }, []);
  return <dialog ref={dialog} onClose={onClose} aria-label={title}><h2>{title}</h2>{children}</dialog>;
}

interface Question {
  title: string; explain: ReactNode; action: string; danger?: boolean; onClose: () => void;
  /** What the message says when it worked */
  done: string;
}

/** One last look before something happens that others notice. */
export function ConfirmDialog({ onConfirm, ...question }: Question & { onConfirm: () => Promise<unknown> }) {
  return <Ask {...question} ready onSubmit={onConfirm} />;
}

const MIN_REASON = 10;

/** Sensitive actions need a written reason. It ends up in the audit log. */
export function ReasonDialog({ max = 500, example, onSubmit, ...question }:
    Question & { max?: number; example: string; onSubmit: (reason: string) => Promise<unknown> }) {
  const [reason, setReason] = useState('');
  const missing = MIN_REASON - reason.trim().length;
  return (
    <Ask {...question} ready={missing <= 0} onSubmit={() => onSubmit(reason.trim())}>
      <Field label="Reason" hint={missing > 0 ? `A short sentence is enough: ${missing} more characters.` : 'Good. This is kept in the activity log.'}>
        {props => (
          <textarea {...props} rows={3} required maxLength={max} value={reason} autoFocus placeholder={`For example: ${example}`}
            onChange={event => setReason(event.target.value)} />
        )}
      </Field>
    </Ask>
  );
}

function Ask({ title, explain, action, danger, done, ready, onSubmit, onClose, children }:
    Question & { ready: boolean; onSubmit: () => Promise<unknown>; children?: ReactNode }) {
  const say = useNotify();
  const [error, setError] = useState<Error | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await onSubmit();
      say(done);
      onClose();
    } catch (e) {
      setError(e as Error);
      setBusy(false);
    }
  }

  return (
    <Dialog title={title} onClose={onClose}>
      <form onSubmit={submit}>
        <div className="explain">{explain}</div>
        {children}
        <Fault error={error} />
        <div className="actions end">
          <button type="button" onClick={onClose}>Cancel</button>
          <button className={danger ? 'danger' : 'primary'} disabled={busy || !ready}>{busy ? 'One moment…' : action}</button>
        </div>
      </form>
    </Dialog>
  );
}

/** Text written by the AI. Shown as plain text, never as HTML, and always marked as such. */
export function AiText({ children }: { children: string }) {
  return (
    <div className="ai">
      <p className="ai-text">{children}</p>
      <p className="small"><Sparkles aria-hidden />Written by AI. Check it against the evidence before you decide.</p>
    </div>
  );
}

// ---------------------------------------------------------------- short messages after something worked

type Tone = 'good' | 'bad';
interface Note { id: number; text: string; tone: Tone }
const NotifyContext = createContext<(text: string, tone?: Tone) => void>(() => {});
export const useNotify = () => useContext(NotifyContext);

export function Notifications({ children }: { children: ReactNode }) {
  const [notes, setNotes] = useState<Note[]>([]);
  const next = useRef(0);
  const timers = useRef(new Set<ReturnType<typeof setTimeout>>());
  const say = useCallback((text: string, tone: Tone = 'good') => {
    const id = next.current++;
    setNotes(all => [...all.slice(-2), { id, text, tone }]);
    timers.current.add(setTimeout(() => setNotes(all => all.filter(note => note.id !== id)), 6_000));
  }, []);
  useEffect(() => {
    const all = timers.current;
    return () => all.forEach(clearTimeout);
  }, []);
  const area = useMemo(() => (
    <div className="notes" role="status" aria-label="Messages">
      {notes.map(note => <Message key={note.id} tone={note.tone}><p>{note.text}</p></Message>)}
    </div>
  ), [notes]);
  return <NotifyContext value={say}>{children}{area}</NotifyContext>;
}
