import { CircleAlert, CircleCheck, RefreshCw, ShieldCheck, Sparkles } from 'lucide-react';
import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { post, request, useAction, useGet, useSend, withParams } from '../api';
import { useSession } from '../auth';
import { ago, many, time } from '../format';
import type { Incident, IncidentDetail, Page as PageOf } from '../types';
import { AiText, Choice, Empty, Facts, Fault, Loaded, Message, Page, Pager, Panel, Person, ReasonDialog, Stamp, Table } from '../ui';
import { ScoreBar, Signals } from './Employee';

const SIZE = 20;
const STATUS = [['OPEN', 'Open'], ['RESOLVED', 'Decided'], ['', 'All']] as const;

export function IncidentsPage() {
  const [status, setStatus] = useState<'OPEN' | 'RESOLVED' | ''>('OPEN');
  const [page, setPage] = useState(0);
  const incidents = useGet<PageOf<Incident>>(withParams('/threats/incidents', { status, page, size: SIZE }));
  return (
    <Page title="Incidents" intro="Cases that need a person to decide."
      actions={<button type="button" className="quiet" onClick={() => void incidents.refetch()}><RefreshCw aria-hidden />Refresh</button>}
      guide={[
        'An incident opens by itself when the risk score of an employee reaches 50.',
        'Open it, read what happened and talk to the employee or their manager.',
        'Decide: a real threat stays blocked. After a false alarm, the employee can work again.',
      ]}>
      <Choice label="Which incidents" value={status} options={STATUS} onChange={value => { setStatus(value); setPage(0); }} />
      <Panel>
        <Loaded query={incidents} empty={{ when: data => data.content.length === 0, show: status === 'OPEN'
          ? <Empty icon={ShieldCheck} title="No open incidents">Nothing needs a decision right now.</Empty> : <Empty title="No incidents here" /> }}>
          {data => (
            <>
              <p className="note">{many(data.totalElements, 'incident')}, newest first</p>
              <Table label="Incidents" head={['Employee', 'Severity', { name: 'Highest score', number: true }, 'Opened', 'State', { name: 'Open', hidden: true }]}
                rows={data.content.map(incident => ({ key: incident.id, cells: [
                  <Person name={incident.employee}>Incident {incident.id}</Person>, <Stamp of={incident.severity} />, incident.peakScore,
                  <span title={time(incident.openedAt)}>{ago(incident.openedAt)}</span>, <Stamp of={incident.verdict ?? incident.status} />,
                  <Link className="button" to={`/incidents/${incident.id}`} aria-label={`Incident ${incident.id}`}>{incident.status === 'OPEN' ? 'Decide' : 'Look'}</Link>,
                ] }))} />
              <Pager page={page} size={SIZE} total={data.totalElements} onPage={setPage} />
            </>
          )}
        </Loaded>
      </Panel>
    </Page>
  );
}

const VERDICTS = {
  CONFIRMED_THREAT: {
    title: 'Confirm a real threat?', action: 'Confirm threat', danger: true, done: 'Incident closed. The employee is blocked',
    explain: 'This closes the incident, and the employee is blocked until someone unblocks them.', example: 'Employee could not explain the downloads, HR is informed',
  },
  FALSE_POSITIVE: {
    title: 'Close as a false alarm?', action: 'Mark as false alarm', danger: false, done: 'Incident closed. The employee can work',
    explain: 'This closes the incident. If the employee is blocked, they can work again immediately.', example: 'Manager confirmed a planned customer mailing',
  },
} as const;

export function IncidentPage() {
  const { id } = useParams();
  const session = useSession();
  const detail = useGet<IncidentDetail>(`/threats/incidents/${id}`);
  const summary = useAction(() => request<{ summary: string | null }>(`/ai/incidents/${id}/summary`));
  const resolve = useSend((body: { verdict: string; note: string }) => post(`/threats/incidents/${id}/resolve`, body));
  const [verdict, setVerdict] = useState<keyof typeof VERDICTS | null>(null);

  return (
    <Page title={`Incident ${id}`} back={{ to: '/incidents', name: 'All incidents' }}
      guide={[
        'Read what happened, from top to bottom. The question below each entry helps you to find a harmless reason.',
        'Not clear? Read the AI summary, and call the employee or their manager.',
        'Then choose under "Your decision". You write one sentence about your reason, so others can understand it later.',
      ]}>
      <Loaded query={detail}>
        {({ incident, employeeBlocked, signals }) => (
          <div className="columns">
            <div>
              <Panel>
                <div className="card-head">
                  <Person name={incident.employee} to={`/employees/${incident.employee}`}>Opened {time(incident.openedAt)}</Person>
                  <span><Stamp of={incident.severity} /> {employeeBlocked && <Stamp of="BLOCKED" />}</span>
                </div>
                <ScoreBar score={incident.peakScore} scale />
                <p className="small">The highest score during this incident.</p>
              </Panel>
              <Panel title="What happened"><Signals signals={signals} /></Panel>
            </div>
            <div>
              {incident.status === 'RESOLVED' ? (
                <Panel title="Decision">
                  <Stamp of={incident.verdict!} />
                  <p className="quote">"{incident.note}"</p>
                  <Facts of={[['Decided by', incident.resolvedBy], ['When', time(incident.resolvedAt)]]} />
                </Panel>
              ) : incident.employee === session.username ? (
                <Panel title="Decision"><Message><p>This is about you, so somebody else has to decide.</p></Message></Panel>
              ) : (
                <Panel title="Your decision" note={employeeBlocked ? 'The employee is blocked and waits for you.' : 'The employee can still work.'}>
                  <div className="verdicts">
                    <button className="bad" aria-label="Confirm threat" onClick={() => setVerdict('CONFIRMED_THREAT')}>
                      <CircleAlert aria-hidden /><span><strong>Real threat</strong><span>There is no good reason. The employee gets or stays blocked.</span></span></button>
                    <button className="good" aria-label="Mark as false alarm" onClick={() => setVerdict('FALSE_POSITIVE')}>
                      <CircleCheck aria-hidden /><span><strong>False alarm</strong><span>There is a good reason. The employee can work again.</span></span></button>
                  </div>
                </Panel>
              )}
              <Panel title="Short summary">
                {summary.data?.summary ? <AiText>{summary.data.summary}</AiText> : (
                  <>
                    <p className="note">{summary.data ? "The AI hasn't written a summary yet. Try again in a minute." : 'The AI wrote down what happened and what to check next.'}</p>
                    <button onClick={() => summary.mutate()} disabled={summary.isPending}>
                      <Sparkles aria-hidden />{summary.isPending ? 'Loading…' : 'Read the AI summary'}
                    </button>
                  </>
                )}
                <Fault error={summary.error} />
              </Panel>
            </div>
          </div>
        )}
      </Loaded>
      {verdict && (
        <ReasonDialog {...VERDICTS[verdict]} onSubmit={note => resolve.mutateAsync({ verdict, note })} onClose={() => setVerdict(null)} />
      )}
    </Page>
  );
}
