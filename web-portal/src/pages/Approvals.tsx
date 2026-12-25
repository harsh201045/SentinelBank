import { Check, RefreshCw, X } from 'lucide-react';
import { useState } from 'react';
import { post, useGet, useSend } from '../api';
import { ago, time, words } from '../format';
import { roleName, ROLES } from '../plain';
import type { AccessRequest } from '../types';
import { ConfirmDialog, Empty, Loaded, Message, Page, Panel, Person, ReasonDialog } from '../ui';

export function ApprovalsPage() {
  const pending = useGet<AccessRequest[]>('/access/requests/pending');
  const approve = useSend((id: number) => post<AccessRequest>(`/access/requests/${id}/approve`));
  const reject = useSend(({ id, reason }: { id: number; reason: string }) => post(`/access/requests/${id}/reject`, { reason }));
  const [deciding, setDeciding] = useState<{ request: AccessRequest; approve: boolean } | null>(null);
  const does = (role: string) => ROLES[role as keyof typeof ROLES]?.does;

  return (
    <Page title="Role requests" intro="Colleagues who need more access and wait for your answer."
      actions={<button type="button" className="quiet" onClick={() => void pending.refetch()}><RefreshCw aria-hidden />Refresh</button>}
      guide={[
        'Read what the role allows, and the reason of your colleague.',
        'Approve only if the work really needs it. If you are not sure, ask them first.',
        'An approved role works within 5 minutes. If you reject, they see your reason.',
      ]}>
      {approve.data && (
        <Message tone="good" role="status">
          <p>{approve.data.employee} gets the role {roleName(approve.data.role)}{approve.data.active ? ' within 5 minutes.' : ' as soon as Keycloak can be reached.'}</p>
        </Message>
      )}
      <Panel>
        <Loaded query={pending} empty={{ when: list => list.length === 0, show: <Empty icon={Check} title="Nothing is waiting for you">New requests also appear on the start page.</Empty> }}>
          {list => (
            <ul className="cards">
              {list.map(request => (
                <li key={request.id}>
                  <div className="card-head">
                    <Person name={request.employee}>{request.branches.map(words).join(', ') || 'No branch'}</Person>
                    <span className="small" title={time(request.requestedAt)}>{ago(request.requestedAt)}</span>
                  </div>
                  <p>Wants to be <strong>{roleName(request.role)}</strong><span className="small">{does(request.role)}</span></p>
                  <p className="quote">"{request.reason}"</p>
                  <div className="actions">
                    <button className="primary" onClick={() => setDeciding({ request, approve: true })}><Check aria-hidden />Approve</button>
                    <button onClick={() => setDeciding({ request, approve: false })}><X aria-hidden />Reject</button>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </Loaded>
      </Panel>
      {deciding && (deciding.approve
        ? <ConfirmDialog title="Give this role?" action="Approve" done={`${deciding.request.employee} gets the role ${roleName(deciding.request.role)}`}
            explain={<p><strong>{deciding.request.employee}</strong> becomes <strong>{roleName(deciding.request.role)}</strong> and can: {does(deciding.request.role)}</p>}
            onConfirm={() => approve.mutateAsync(deciding.request.id)} onClose={() => setDeciding(null)} />
        : <ReasonDialog title="Reject this request?" action="Reject request" danger done="Request rejected" example="Your team already has two tellers this month"
            explain={`${deciding.request.employee} asked for the role ${roleName(deciding.request.role)}. They will see your reason.`}
            onSubmit={reason => reject.mutateAsync({ id: deciding.request.id, reason })} onClose={() => setDeciding(null)} />)}
    </Page>
  );
}
