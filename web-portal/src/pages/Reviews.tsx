import { useState } from 'react';
import { post, useGet, useSend } from '../api';
import { hasAny, useSession } from '../auth';
import { day, words } from '../format';
import type { AccessReview, ReviewItem } from '../types';
import { Fault, Field, Loaded, Page, Panel, ReasonDialog, Stamp, Table } from '../ui';

export function ReviewsPage() {
  const session = useSession();
  const reviews = useGet<AccessReview[]>('/access/reviews');
  const start = useSend(() => post<AccessReview>('/access/reviews'));
  const [chosen, setChosen] = useState<number | null>(null);
  const review = reviews.data?.find(r => r.id === chosen) ?? reviews.data?.[0];

  return (
    <Page title="Access reviews" intro="Once a quarter, someone confirms or removes every role of every employee."
      actions={hasAny(session, ['ADMIN']) && <button disabled={start.isPending} onClick={() => start.mutate()}>Start this quarter's review</button>}>
      <Fault error={start.error} />
      <Loaded query={reviews} empty={{ when: list => list.length === 0, text: 'No review has started yet.' }}>
        {list => (
          <>
            <div className="inline">
              <Field label="Review">
                {props => (
                  <select {...props} value={review?.id} onChange={event => setChosen(Number(event.target.value))}>
                    {list.map(r => <option key={r.id} value={r.id}>{r.name}</option>)}
                  </select>
                )}
              </Field>
            </div>
            {review && <Items review={review} />}
          </>
        )}
      </Loaded>
    </Page>
  );
}

function Items({ review }: { review: AccessReview }) {
  const session = useSession();
  const canDecide = hasAny(session, ['BRANCH_MANAGER', 'ADMIN']);
  const items = useGet<ReviewItem[]>(`/access/reviews/${review.id}/items`);
  const decide = useSend(({ id, ...body }: { id: number; decision: 'KEEP' | 'REVOKE'; note: string }) =>
    post(`/access/reviews/items/${id}`, body));
  const [deciding, setDeciding] = useState<{ item: ReviewItem; decision: 'KEEP' | 'REVOKE' } | null>(null);

  return (
    <Panel title={review.name} note={`${review.items - review.undecided} of ${review.items} roles decided. Due ${day(review.dueAt)}.`}>
      <Loaded query={items} empty={{ when: list => list.length === 0, text: 'There is nothing for you to decide in this review.' }}>
        {list => (
          <Table label="Roles in this review" head={['Employee', 'Branch', 'Role', 'Decision', 'Note']}>
            {list.map(item => (
              <tr key={item.id}>
                <td>{item.employee}</td>
                <td>{item.branches.map(words).join(', ')}</td>
                <td>{words(item.role)}{item.conflictsWith.length > 0 &&
                  <><br /><span className="warning">Conflicts with {item.conflictsWith.map(words).join(', ')}</span></>}</td>
                <td>
                  {item.decision ? <Stamp of={item.decision} />
                    : canDecide && item.employee !== session.username ? (
                      <div className="actions">
                        <button onClick={() => setDeciding({ item, decision: 'KEEP' })}>Keep</button>
                        <button onClick={() => setDeciding({ item, decision: 'REVOKE' })}>Remove</button>
                      </div>
                    ) : <span className="small">Not decided</span>}
                </td>
                <td>{item.note}{item.decidedBy && <><br /><span className="small">{item.decidedBy}</span></>}</td>
              </tr>
            ))}
          </Table>
        )}
      </Loaded>
      {deciding && (
        <ReasonDialog title={deciding.decision === 'KEEP' ? 'Keep role' : 'Remove role'} danger={deciding.decision === 'REVOKE'}
          action={deciding.decision === 'KEEP' ? 'Keep role' : 'Remove role'}
          explain={`${deciding.item.employee}: ${words(deciding.item.role)}`}
          onSubmit={note => decide.mutateAsync({ id: deciding.item.id, decision: deciding.decision, note })}
          onClose={() => setDeciding(null)} />
      )}
    </Panel>
  );
}
