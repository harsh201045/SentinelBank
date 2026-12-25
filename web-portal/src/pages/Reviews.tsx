import { Check, PartyPopper, Play, TriangleAlert, X } from 'lucide-react';
import { useState } from 'react';
import { post, useGet, useSend } from '../api';
import { hasAny, useSession } from '../auth';
import { day, words } from '../format';
import { roleName, ROLES } from '../plain';
import type { AccessReview, ReviewItem } from '../types';
import { Choice, ConfirmDialog, Empty, Field, Loaded, Page, Panel, Person, ReasonDialog, Stamp } from '../ui';

export function ReviewsPage() {
  const admin = hasAny(useSession(), ['ADMIN']);
  const reviews = useGet<AccessReview[]>('/access/reviews');
  const start = useSend(() => post<AccessReview>('/access/reviews'));
  const [chosen, setChosen] = useState<number | null>(null);
  const [starting, setStarting] = useState(false);
  const review = reviews.data?.find(r => r.id === chosen) ?? reviews.data?.[0];

  return (
    <Page title="Access reviews" intro="Once a quarter: does everyone still need what they can do?"
      actions={admin && <button onClick={() => setStarting(true)}><Play aria-hidden />Start this quarter's review</button>}
      guide={[
        'You see one entry for every role of every person you may decide about.',
        'Press Keep if they still need it for their work. Press Remove if they changed jobs or never use it.',
        'You write one sentence each time. A removed role stops working within minutes.',
      ]}>
      <Loaded query={reviews} empty={{ when: list => list.length === 0, show: <Panel><Empty title="No review has started yet">
        {admin ? 'Start one with the button above.' : 'An administrator starts it, or it starts by itself.'}</Empty></Panel> }}>
        {list => (
          <>
            {list.length > 1 && (
              <div className="toolbar">
                <Field label="Review">
                  {props => (
                    <select {...props} value={review?.id} onChange={event => setChosen(Number(event.target.value))}>
                      {list.map(r => <option key={r.id} value={r.id}>{r.name}</option>)}
                    </select>
                  )}
                </Field>
              </div>
            )}
            {review && <Items key={review.id} review={review} />}
          </>
        )}
      </Loaded>
      {starting && (
        <ConfirmDialog title="Start this quarter's review?" action="Start review" done="The review has started"
          explain="Managers and administrators then see every role that they have to decide about."
          onConfirm={() => start.mutateAsync()} onClose={() => setStarting(false)} />
      )}
    </Page>
  );
}

function Items({ review }: { review: AccessReview }) {
  const session = useSession();
  const canDecide = hasAny(session, ['BRANCH_MANAGER', 'ADMIN']);
  const items = useGet<ReviewItem[]>(`/access/reviews/${review.id}/items`);
  const decide = useSend(({ id, ...body }: { id: number; decision: 'KEEP' | 'REVOKE'; note: string }) =>
    post(`/access/reviews/items/${id}`, body));
  const [show, setShow] = useState<'OPEN' | 'ALL'>('OPEN');
  const [deciding, setDeciding] = useState<{ item: ReviewItem; decision: 'KEEP' | 'REVOKE' } | null>(null);
  const decided = review.items - review.undecided;

  return (
    <Panel title={review.name} note={`Decide until ${day(review.dueAt)}`}>
      <div className="meter">
        <div className="track"><div className="fill good" style={{ width: `${review.items ? (decided / review.items) * 100 : 0}%` }} /></div>
        <span>{decided} of {review.items} roles decided in the whole bank</span>
      </div>
      <Loaded query={items} empty={{ when: list => list.length === 0, show: <Empty title="Nothing for you to decide in this review" /> }}>
        {list => {
          const open = list.filter(item => !item.decision);
          const shown = show === 'OPEN' ? open : list;
          return (
            <>
              <Choice label="Which roles" value={show} onChange={setShow} options={[['OPEN', `Not decided ${open.length}`], ['ALL', `All ${list.length}`]]} />
              {shown.length === 0 ? <Empty icon={PartyPopper} title="All done">Every role in your list is decided.</Empty> : (
                <ul className="review">
                  {shown.map(item => (
                    <li key={item.id}>
                      <Person name={item.employee}>{item.branches.map(words).join(', ') || 'No branch'}</Person>
                      <div>
                        <strong>{roleName(item.role)}</strong><p className="small">{ROLES[item.role as keyof typeof ROLES]?.does}</p>
                        {item.conflictsWith.length > 0 && <p className="warning"><TriangleAlert aria-hidden />Must not be combined with {item.conflictsWith.map(roleName).join(', ')}</p>}
                        {item.note && <p className="quote">"{item.note}" <span className="small">{item.decidedBy}</span></p>}
                      </div>
                      {item.decision ? <Stamp of={item.decision}>{item.decision === 'KEEP' ? 'Kept' : 'Removed'}</Stamp>
                        : item.employee === session.username ? <span className="small">Yours: someone else decides</span>
                        : canDecide ? (
                          <div className="actions">
                            <button aria-label={`Keep ${roleName(item.role)} for ${item.employee}`} onClick={() => setDeciding({ item, decision: 'KEEP' })}><Check aria-hidden />Keep</button>
                            <button aria-label={`Remove ${roleName(item.role)} from ${item.employee}`} onClick={() => setDeciding({ item, decision: 'REVOKE' })}><X aria-hidden />Remove</button>
                          </div>
                        ) : <span className="small">Not decided</span>}
                    </li>
                  ))}
                </ul>
              )}
            </>
          );
        }}
      </Loaded>
      {deciding && (
        <ReasonDialog title={deciding.decision === 'KEEP' ? 'Keep this role?' : 'Remove this role?'} danger={deciding.decision === 'REVOKE'}
          action={deciding.decision === 'KEEP' ? 'Keep role' : 'Remove role'} done={deciding.decision === 'KEEP' ? 'Role kept' : 'Role removed'}
          example={deciding.decision === 'KEEP' ? 'Still works at the counter every day' : 'Moved to another department in November'}
          explain={<p><strong>{deciding.item.employee}</strong>, role <strong>{roleName(deciding.item.role)}</strong></p>}
          onSubmit={note => decide.mutateAsync({ id: deciding.item.id, decision: deciding.decision, note })}
          onClose={() => setDeciding(null)} />
      )}
    </Panel>
  );
}
