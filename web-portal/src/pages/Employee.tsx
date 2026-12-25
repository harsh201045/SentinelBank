import { Ban, LockOpen, ShieldCheck, Sparkles } from 'lucide-react';
import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { post, useAction, useGet, useSend } from '../api';
import { useSession } from '../auth';
import { time } from '../format';
import { CHECKS, riskLevel } from '../plain';
import type { EmployeeRisk, Signal } from '../types';
import { AiText, Empty, Fault, Loaded, Message, Page, Panel, ReasonDialog, Stamp } from '../ui';

/** 0 to 100, with marks where an incident opens (50) and where the employee is blocked (above 80). */
export function ScoreBar({ score, scale }: { score: number; scale?: boolean }) {
  const level = riskLevel(score);
  return (
    <div className="score">
      <div className="score-text"><strong>{score}</strong><span>of 100</span><b className={level.tone}>{level.name}</b></div>
      <div className="track" aria-hidden="true">
        <div className={`fill ${level.tone}`} style={{ width: `${Math.min(100, score)}%` }} />
        <i style={{ left: '50%' }} /><i style={{ left: '80%' }} />
      </div>
      {scale && <div className="scale" aria-hidden="true"><span style={{ left: '50%' }}>50 incident</span><span style={{ left: '80%' }}>80 blocked</span></div>}
    </div>
  );
}

/** What happened, and for each kind of evidence the question an analyst should ask. */
export function Signals({ signals }: { signals: Signal[] }) {
  const asked = new Set<string>();
  return signals.length === 0 ? <Empty icon={ShieldCheck} title="Nothing suspicious">No evidence is counted right now.</Empty> : (
    <ol className="evidence">
      {signals.map((signal, i) => {
        const question = asked.has(signal.rule) ? undefined : CHECKS[signal.rule];
        asked.add(signal.rule);
        return (
          <li key={i}>
            <span className="when">{time(signal.occurredAt)}</span>
            <div><strong>{signal.description}</strong>{question && <p className="small">Ask: {question}</p>}</div>
            <span className="points" title="Points added to the risk score">+{signal.points}</span>
          </li>
        );
      })}
    </ol>
  );
}

export function EmployeePage() {
  const { username = '' } = useParams();
  const session = useSession();
  const risk = useGet<EmployeeRisk>(`/threats/employees/${username}`);
  const explain = useAction(() => post<{ explanation: string }>(`/ai/employees/${username}/explain-risk`));
  const change = useSend(({ action, reason }: { action: 'block' | 'unblock'; reason: string }) =>
    post(`/threats/employees/${username}/${action}`, { reason }));
  const [asking, setAsking] = useState<'block' | 'unblock' | null>(null);
  const own = username === session.username;

  return (
    <Page title={username} back={{ to: '/security', name: 'Security desk' }}
      intro={risk.data?.blocked && <Stamp of="BLOCKED" />}
      guide={[
        'The score adds up unusual things. It says "look here", not "guilty".',
        'Read what happened, and ask the question below each entry. A short phone call often explains it.',
        'Block access if you believe that harm could happen right now. You can undo it later.',
      ]}>
      <Loaded query={risk}>
        {data => (
          <div className="columns">
            <div>
              <Panel title="Risk score">
                <ScoreBar score={data.score} scale />
                <p>{riskLevel(data.score).says}</p>
              </Panel>
              <Panel title="What happened"><Signals signals={data.signals} /></Panel>
            </div>
            <div>
              <Panel title={data.blocked ? 'Access is blocked' : 'Access'}>
                {own ? <Message><p>This is you. Somebody else has to decide about your access.</p></Message> : data.blocked ? (
                  <>
                    <p>The system refuses everything this employee tries. If an incident is open, decide it first under <Link to="/incidents">Incidents</Link>.</p>
                    <button onClick={() => setAsking('unblock')}><LockOpen aria-hidden />Let them work again</button>
                  </>
                ) : (
                  <>
                    <p>This employee can work normally.</p>
                    <button className="danger" onClick={() => setAsking('block')}><Ban aria-hidden />Block access</button>
                  </>
                )}
              </Panel>
              <Panel title="Explain it to me">
                {explain.data ? <AiText>{explain.data.explanation}</AiText> : (
                  <>
                    <p className="note">The AI describes in a few sentences why the score is what it is.</p>
                    <button onClick={() => explain.mutate()} disabled={explain.isPending}>
                      <Sparkles aria-hidden />{explain.isPending ? 'Writing, a few seconds…' : 'Explain this score'}
                    </button>
                  </>
                )}
                <Fault error={explain.error} />
              </Panel>
            </div>
          </div>
        )}
      </Loaded>
      {asking && (
        <ReasonDialog title={asking === 'block' ? `Block ${username}?` : `Let ${username} work again?`} danger={asking === 'block'}
          action={asking === 'block' ? 'Block access' : 'Unblock'} done={asking === 'block' ? `${username} is blocked` : `${username} can work again`}
          example={asking === 'block' ? 'Manager reported by phone that the laptop was stolen' : 'Manager confirmed that the work was planned'}
          explain={asking === 'block' ? 'They are stopped immediately, on every page. You can undo this later.'
            : 'They can continue immediately, and their risk score starts again from 0.'}
          onSubmit={reason => change.mutateAsync({ action: asking, reason })}
          onClose={() => setAsking(null)} />
      )}
    </Page>
  );
}
