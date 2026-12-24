import { useState, type FormEvent } from 'react';
import { post, useAction } from '../api';
import { time, words } from '../format';
import type { LogAnswer } from '../types';
import { AiText, Fault, Field, Page, Panel, Stamp, Table } from '../ui';

const EXAMPLES = [
  'Who accessed VIP accounts after 10 PM this week?',
  'What was ravi.teller refused yesterday?',
  'Which roles were granted this month?',
];

export function AskPage() {
  const [question, setQuestion] = useState('');
  const ask = useAction((text: string) => post<LogAnswer>('/ai/logs/ask', { question: text }));

  function submit(event: FormEvent) {
    event.preventDefault();
    ask.mutate(question.trim());
  }

  return (
    <Page title="Ask the log" intro="Ask in plain English. Use usernames, such as ravi.teller. Your question is recorded.">
      <form className="ask" onSubmit={submit}>
        <Field label="Question">
          {props => <textarea {...props} rows={2} required minLength={5} maxLength={500} value={question}
            onChange={event => setQuestion(event.target.value)} />}
        </Field>
        <button className="primary" disabled={ask.isPending || question.trim().length < 5}>{ask.isPending ? 'Searching…' : 'Ask'}</button>
      </form>
      {!ask.data && !ask.isPending && (
        <div className="examples">
          <p className="small">For example:</p>
          {EXAMPLES.map(example => <button key={example} type="button" onClick={() => setQuestion(example)}>{example}</button>)}
        </div>
      )}
      <Fault error={ask.error} />
      {ask.data && !ask.isPending && <Answer answer={ask.data} />}
    </Page>
  );
}

function Answer({ answer }: { answer: LogAnswer }) {
  const { result } = answer;
  const filters = Object.entries(answer.filters).filter(([name, value]) =>
    !['answerable', 'interpretation'].includes(name) && value !== '' && value !== false && value !== 'ANY'
    && !(Array.isArray(value) && value.length === 0));
  return (
    <>
      <Panel title={answer.question}>
        {answer.answer ? <AiText>{answer.answer}</AiText>
          : <p>The search worked, but the AI couldn't describe the result. The entries are below.</p>}
      </Panel>
      <Panel title="How it searched" note={answer.interpretation}>
        <dl className="facts">
          {filters.map(([name, value]) => (
            <div key={name} className="fact">
              <dt>{words(name.replace(/([A-Z])/g, '_$1').toUpperCase())}</dt>
              <dd>{value === true ? 'Yes' : Array.isArray(value) ? value.join(', ') : String(value).replace('T', ' ')}</dd>
            </div>
          ))}
        </dl>
      </Panel>
      <Panel title={`Matching entries: ${result.total.toLocaleString('en-IN')}`}
        note={result.total > result.events.length ? `The newest ${result.events.length} are listed.` : undefined}>
        {result.events.length > 0 && (
          <Table label="Matching entries" head={['When', 'Employee', 'Action', 'ID', 'Branch', 'Outcome']}>
            {result.events.map(event => (
              <tr key={event.eventId}>
                <td>{time(event.timestamp)}</td>
                <td>{event.actor}</td>
                <td>{words(event.action)}</td>
                <td><code>{event.resourceId}</code></td>
                <td>{event.branch && words(event.branch)}</td>
                <td><Stamp of={event.outcome} /></td>
              </tr>
            ))}
          </Table>
        )}
      </Panel>
    </>
  );
}
