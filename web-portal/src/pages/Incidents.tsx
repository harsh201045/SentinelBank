import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { post, request, useAction, useGet, useSend, withParams } from '../api';
import { useSession } from '../auth';
import { time } from '../format';
import type { Incident, IncidentDetail, Page as PageOf } from '../types';
import { AiText, Fault, Field, Loaded, Page, Pager, Panel, ReasonDialog, Stamp, Table } from '../ui';
import { ScoreBar, Signals } from './Employee';

const SIZE = 20;

export function IncidentsPage() {
  const [status, setStatus] = useState('OPEN');
  const [page, setPage] = useState(0);
  const incidents = useGet<PageOf<Incident>>(withParams('/threats/incidents', { status, page, size: SIZE }));
  return (
    <Page title="Incidents" intro="Opened automatically when an employee reaches a risk score of 50."
      actions={<button type="button" onClick={() => void incidents.refetch()}>Reload</button>}>
      <div className="inline">
        <Field label="Show">
          {props => (
            <select {...props} value={status} onChange={event => { setStatus(event.target.value); setPage(0); }}>
              <option value="OPEN">Open</option>
              <option value="RESOLVED">Resolved</option>
              <option value="">All</option>
            </select>
          )}
        </Field>
      </div>
      <Panel>
        <Loaded query={incidents} empty={{ when: data => data.content.length === 0, text: 'No incidents here.' }}>
          {data => (
            <>
              <Table label="Incidents" head={['Incident', 'Employee', 'Severity', <span className="num">Highest score</span>, 'Opened', 'State']}>
                {data.content.map(incident => (
                  <tr key={incident.id}>
                    <td><Link to={`/incidents/${incident.id}`}>Incident {incident.id}</Link></td>
                    <td>{incident.employee}</td>
                    <td><Stamp of={incident.severity} /></td>
                    <td className="num">{incident.peakScore}</td>
                    <td>{time(incident.openedAt)}</td>
                    <td><Stamp of={incident.verdict ?? incident.status} /></td>
                  </tr>
                ))}
              </Table>
              <Pager page={page} size={SIZE} total={data.totalElements} onPage={setPage} />
            </>
          )}
        </Loaded>
      </Panel>
    </Page>
  );
}

export function IncidentPage() {
  const { id } = useParams();
  const session = useSession();
  const detail = useGet<IncidentDetail>(`/threats/incidents/${id}`);
  const summary = useAction(() => request<{ summary: string | null }>(`/ai/incidents/${id}/summary`));
  const resolve = useSend((body: { verdict: string; note: string }) => post(`/threats/incidents/${id}/resolve`, body));
  const [verdict, setVerdict] = useState<'FALSE_POSITIVE' | 'CONFIRMED_THREAT' | null>(null);
  const canDecide = detail.data?.incident.status === 'OPEN' && detail.data.incident.employee !== session.username;

  return (
    <Page title={`Incident ${id}`} intro={<Link to="/incidents">All incidents</Link>}
      actions={canDecide && (
        <>
          <button className="danger" onClick={() => setVerdict('CONFIRMED_THREAT')}>Confirm threat</button>
          <button onClick={() => setVerdict('FALSE_POSITIVE')}>Mark as false alarm</button>
        </>
      )}>
      <Loaded query={detail}>
        {({ incident, employeeBlocked, signals }) => (
          <>
            <Panel title="Case">
              <dl className="facts">
                <dt>Employee</dt>
                <dd><Link to={`/employees/${incident.employee}`}>{incident.employee}</Link> {employeeBlocked && <Stamp of="BLOCKED" />}</dd>
                <dt>Severity</dt><dd><Stamp of={incident.severity} /></dd>
                <dt>Highest score</dt><dd><ScoreBar score={incident.peakScore} /></dd>
                <dt>Opened</dt><dd>{time(incident.openedAt)}</dd>
                {incident.resolvedAt && (
                  <>
                    <dt>Decision</dt><dd><Stamp of={incident.verdict!} /> by {incident.resolvedBy}, {time(incident.resolvedAt)}</dd>
                    <dt>Note</dt><dd>{incident.note}</dd>
                  </>
                )}
              </dl>
            </Panel>
            <Panel title="Evidence"><Signals signals={signals} /></Panel>
            <Panel title="Summary">
              {summary.data?.summary ? <AiText>{summary.data.summary}</AiText> : (
                <>
                  {summary.data && <p>The AI hasn't written a summary yet. Try again in a minute.</p>}
                  <button onClick={() => summary.mutate()} disabled={summary.isPending}>
                    {summary.isPending ? 'Loading…' : 'Read the AI summary'}
                  </button>
                </>
              )}
              <Fault error={summary.error} />
            </Panel>
          </>
        )}
      </Loaded>
      {verdict && (
        <ReasonDialog title={verdict === 'CONFIRMED_THREAT' ? 'Confirm threat' : 'Mark as false alarm'}
          action={verdict === 'CONFIRMED_THREAT' ? 'Confirm threat' : 'Mark as false alarm'} danger={verdict === 'CONFIRMED_THREAT'}
          explain={verdict === 'CONFIRMED_THREAT' ? 'This closes the incident as a real threat.'
            : 'This closes the incident. If the employee is blocked, they can work again.'}
          onSubmit={note => resolve.mutateAsync({ verdict, note })} onClose={() => setVerdict(null)} />
      )}
    </Page>
  );
}
