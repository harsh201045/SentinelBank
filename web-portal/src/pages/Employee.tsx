import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { post, useAction, useGet, useSend } from '../api';
import { useSession } from '../auth';
import { time, words } from '../format';
import type { EmployeeRisk, Signal } from '../types';
import { AiText, Fault, Loaded, Page, Panel, ReasonDialog, Stamp, Table } from '../ui';

/** 0 to 100, with marks where an incident opens (50) and where the employee is blocked (above 80). */
export function ScoreBar({ score }: { score: number }) {
  const level = score > 80 ? 'bad' : score >= 50 ? 'warn' : 'calm';
  return (
    <div className="score">
      <div className="track" aria-hidden="true">
        <div className={`fill ${level}`} style={{ width: `${Math.min(100, score)}%` }} />
        <i style={{ left: '50%' }} /><i style={{ left: '80%' }} />
      </div>
      <span><strong>{score}</strong> of 100</span>
    </div>
  );
}

export function Signals({ signals }: { signals: Signal[] }) {
  return signals.length === 0 ? <p className="empty">Nothing suspicious is counted right now.</p> : (
    <Table label="Evidence" head={['When', 'What happened', 'Rule', <span className="num">Points</span>]}>
      {signals.map((signal, i) => (
        <tr key={i}>
          <td>{time(signal.occurredAt)}</td>
          <td>{signal.description}</td>
          <td>{words(signal.rule)}</td>
          <td className="num">{signal.points}</td>
        </tr>
      ))}
    </Table>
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
    <Page title={username} intro={<Link to="/security">Security desk</Link>}
      actions={risk.data && !own && (risk.data.blocked
        ? <button onClick={() => setAsking('unblock')}>Unblock</button>
        : <button className="danger" onClick={() => setAsking('block')}>Block access</button>)}>
      <Loaded query={risk}>
        {data => (
          <>
            <Panel title="Risk score">
              {data.blocked && <p><Stamp of="BLOCKED" /> Every request of this employee is refused.</p>}
              <ScoreBar score={data.score} />
              <Signals signals={data.signals} />
            </Panel>
            <Panel title="Explanation">
              {explain.data ? <AiText>{explain.data.explanation}</AiText>
                : <button onClick={() => explain.mutate()} disabled={explain.isPending}>
                    {explain.isPending ? 'Writing…' : 'Explain this score with AI'}
                  </button>}
              <Fault error={explain.error} />
            </Panel>
          </>
        )}
      </Loaded>
      {asking && (
        <ReasonDialog title={asking === 'block' ? `Block ${username}` : `Unblock ${username}`} danger={asking === 'block'}
          action={asking === 'block' ? 'Block access' : 'Unblock'}
          explain={asking === 'block' ? 'All requests of this employee are refused from now on.'
            : 'The employee can work again immediately.'}
          onSubmit={reason => change.mutateAsync({ action: asking, reason })}
          onClose={() => setAsking(null)} />
      )}
    </Page>
  );
}
