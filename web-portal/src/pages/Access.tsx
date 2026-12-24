import { useState, type FormEvent } from 'react';
import { post, useAction, useGet, useSend } from '../api';
import { reloadRoles, useSession } from '../auth';
import { time, words } from '../format';
import type { AccessRequest } from '../types';
import { Fault, Field, Loaded, Page, Panel, Stamp, Table } from '../ui';

export function AccessPage() {
  const session = useSession();
  const mine = useGet<AccessRequest[]>('/access/requests/mine');
  const roles = useGet<string[]>('/access/roles');
  const [role, setRole] = useState('');
  const [reason, setReason] = useState('');
  const create = useSend(() => post<AccessRequest>('/access/requests', { role, reason: reason.trim() }));
  const update = useAction(reloadRoles);
  const waitingForToken = mine.data?.some(request => request.active && !(session.roles as string[]).includes(request.role));

  function submit(event: FormEvent) {
    event.preventDefault();
    create.mutate(undefined, { onSuccess: () => { setRole(''); setReason(''); } });
  }

  return (
    <Page title="My access" intro="Request a role you need for your work. Your manager or an administrator decides.">
      <Panel title="My requests">
        {waitingForToken && (
          <div className="result">
            <p>A role you requested may be ready to use.</p>
            <button onClick={() => update.mutate()} disabled={update.isPending}>Update my access</button>
          </div>
        )}
        <Loaded query={mine} empty={{ when: list => list.length === 0, text: 'You have not requested anything yet.' }}>
          {list => (
            <Table label="My requests" head={['Role', 'Requested', 'Reason', 'State', 'Decision']}>
              {list.map(request => (
                <tr key={request.id}>
                  <td>{words(request.role)}</td>
                  <td>{time(request.requestedAt)}</td>
                  <td>{request.reason}</td>
                  <td><Stamp of={request.status} /></td>
                  <td>{request.decidedBy && `${request.decidedBy}, ${time(request.decidedAt)}`}{request.decisionNote && <><br />{request.decisionNote}</>}</td>
                </tr>
              ))}
            </Table>
          )}
        </Loaded>
      </Panel>
      <Panel title="Request a role">
        <form className="form" onSubmit={submit}>
          <Field label="Role">
            {props => (
              <select {...props} required value={role} onChange={event => setRole(event.target.value)}>
                <option value="" disabled>Choose a role</option>
                {roles.data?.filter(r => !(session.roles as string[]).includes(r)).map(r => <option key={r} value={r}>{words(r)}</option>)}
              </select>
            )}
          </Field>
          <Field label="Why do you need it?" hint="At least 10 characters.">
            {props => <textarea {...props} rows={3} required minLength={10} maxLength={500} value={reason} onChange={event => setReason(event.target.value)} />}
          </Field>
          <Fault error={create.error ?? roles.error} />
          <button className="primary" disabled={create.isPending}>Request role</button>
        </form>
      </Panel>
    </Page>
  );
}
