import { useState } from 'react';
import { post, useGet, useSend } from '../api';
import { time, words } from '../format';
import type { AccessRequest } from '../types';
import { Fault, Loaded, Page, Panel, ReasonDialog, Stamp, Table } from '../ui';

export function ApprovalsPage() {
  const pending = useGet<AccessRequest[]>('/access/requests/pending');
  const approve = useSend((id: number) => post<AccessRequest>(`/access/requests/${id}/approve`));
  const reject = useSend(({ id, reason }: { id: number; reason: string }) => post(`/access/requests/${id}/reject`, { reason }));
  const [rejecting, setRejecting] = useState<AccessRequest | null>(null);

  return (
    <Page title="Approvals" intro="Role requests waiting for your decision."
      actions={<button onClick={() => void pending.refetch()}>Reload</button>}>
      {approve.data && (
        <div className="result" role="status">
          <Stamp of="APPROVED" />
          <p>{approve.data.employee} gets the role {words(approve.data.role)}
            {approve.data.active ? ' within 5 minutes.' : ' as soon as Keycloak can be reached.'}</p>
        </div>
      )}
      <Fault error={approve.error} />
      <Panel>
        <Loaded query={pending} empty={{ when: list => list.length === 0, text: 'Nothing is waiting for you.' }}>
          {list => (
            <Table label="Role requests" head={['Employee', 'Branch', 'Role', 'Reason', 'Requested', '']}>
              {list.map(request => (
                <tr key={request.id}>
                  <td>{request.employee}</td>
                  <td>{request.branches.map(words).join(', ')}</td>
                  <td>{words(request.role)}</td>
                  <td>{request.reason}</td>
                  <td>{time(request.requestedAt)}</td>
                  <td>
                    <div className="actions">
                      <button className="primary" disabled={approve.isPending} onClick={() => approve.mutate(request.id)}>Approve</button>
                      <button onClick={() => setRejecting(request)}>Reject</button>
                    </div>
                  </td>
                </tr>
              ))}
            </Table>
          )}
        </Loaded>
      </Panel>
      {rejecting && (
        <ReasonDialog title="Reject request" action="Reject request" danger
          explain={`${rejecting.employee} asked for the role ${words(rejecting.role)}. They will see your reason.`}
          onSubmit={reason => reject.mutateAsync({ id: rejecting.id, reason })} onClose={() => setRejecting(null)} />
      )}
    </Page>
  );
}
