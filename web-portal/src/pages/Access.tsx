import { KeyRound } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { post, useAction, useGet, useSend } from '../api';
import { reloadRoles, useSession } from '../auth';
import { time, words } from '../format';
import { conflictsWith, roleName, ROLES } from '../plain';
import type { AccessRequest } from '../types';
import { Empty, Fault, Field, Loaded, Message, Page, Panel, Stamp, useNotify } from '../ui';

export function AccessPage() {
  const session = useSession();
  const say = useNotify();
  const held = session.roles as string[];
  const mine = useGet<AccessRequest[]>('/access/requests/mine');
  const roles = useGet<string[]>('/access/roles');
  const [role, setRole] = useState('');
  const [reason, setReason] = useState('');
  const create = useSend(() => post<AccessRequest>('/access/requests', { role, reason: reason.trim() }));
  const update = useAction(reloadRoles);
  const ready = mine.data?.find(request => request.active && !held.includes(request.role));
  const waiting = new Set(mine.data?.filter(request => request.status === 'PENDING').map(request => request.role));
  const missing = 10 - reason.trim().length;
  const conflicts = role ? conflictsWith(role, held) : [];

  function submit(event: FormEvent) {
    event.preventDefault();
    create.mutate(undefined, {
      onSuccess: () => {
        say(`Your request for the role ${roleName(role)} was sent`);
        setRole('');
        setReason('');
      },
    });
  }

  return (
    <Page title="My access" intro="What you may do here, and how to get more if your work needs it."
      guide={[
        'Choose the role that fits your work, and write in one sentence why you need it.',
        'Your branch manager or an administrator decides. You see the answer here and on the start page.',
        'After an approval, press "Start using it". New pages then appear in your menu.',
      ]}>
      {ready && (
        <Message tone="good" action={<button className="primary" onClick={() => update.mutate()} disabled={update.isPending}><KeyRound aria-hidden />Start using it</button>}>
          <p>The role {roleName(ready.role)} was approved and may be ready to use.</p>
        </Message>
      )}
      <Fault error={update.error} />
      <Panel title="Your roles" note={session.branches.length > 0 ? `You work for: ${session.branches.map(words).join(', ')}` : undefined}>
        <ul className="roles">
          {session.roles.filter(r => r in ROLES).map(r => <li key={r}><KeyRound aria-hidden /><div><strong>{roleName(r)}</strong><p>{ROLES[r].does}</p></div></li>)}
        </ul>
      </Panel>
      <Panel title="Ask for another role">
        <Loaded query={roles}>
          {list => {
            const free = list.filter(r => !held.includes(r));
            return free.length === 0 ? <Empty title="You already have every role you can ask for" /> : (
              <form className="form wide" onSubmit={submit}>
                <fieldset className="role-choice">
                  <legend>Which role do you need?</legend>
                  {free.map(r => (
                    <label key={r}>
                      <input type="radio" name="role" required value={r} checked={role === r} disabled={waiting.has(r)} onChange={() => setRole(r)} />
                      <span><strong>{roleName(r)}</strong> {waiting.has(r) && <Stamp of="PENDING" />}<span className="small">{ROLES[r as keyof typeof ROLES]?.does}</span></span>
                    </label>
                  ))}
                </fieldset>
                {conflicts.length > 0 && (
                  <Message tone="warn"><p>This role can't be combined with your role {conflicts.map(roleName).join(', ')}, so the request will probably be refused.
                    One person must not be able to start something and also check it.</p></Message>
                )}
                {role && (
                  <Field label="Why do you need it?" hint={missing > 0 ? `One sentence is enough: ${missing} more characters.` : 'Good. The person who decides will read this.'}>
                    {props => <textarea {...props} rows={3} required minLength={10} maxLength={500} value={reason}
                      placeholder="For example: I help at the counter in January" onChange={event => setReason(event.target.value)} />}
                  </Field>
                )}
                <Fault error={create.error} />
                <button className="primary" disabled={create.isPending || !role || missing > 0}>{create.isPending ? 'Sending…' : 'Send request'}</button>
              </form>
            );
          }}
        </Loaded>
      </Panel>
      <Panel title="Your requests">
        <Loaded query={mine} empty={{ when: list => list.length === 0, show: <Empty title="No requests yet">When you ask for a role, you can follow it here.</Empty> }}>
          {list => <ul className="cards">{list.map(request => <Request key={request.id} request={request} />)}</ul>}
        </Loaded>
      </Panel>
    </Page>
  );
}

function Request({ request }: { request: AccessRequest }) {
  const decided = request.status !== 'PENDING';
  return (
    <li>
      <div className="card-head"><strong>{roleName(request.role)}</strong><Stamp of={request.status} /></div>
      <p className="quote">"{request.reason}"</p>
      <ol className="track-steps">
        <li className="done">Sent<span>{time(request.requestedAt)}</span></li>
        <li className={decided ? 'done' : 'now'}>{decided ? words(request.status) : 'Waiting for a decision'}
          <span>{decided ? `${request.decidedBy}, ${time(request.decidedAt)}` : 'by your manager or an administrator'}</span></li>
        {request.status === 'APPROVED' && <li className={request.active ? 'done' : 'now'}>{request.active ? 'Role given' : 'Being set up'}</li>}
      </ol>
      {request.decisionNote && <Message><p>{request.decisionNote}</p></Message>}
    </li>
  );
}
