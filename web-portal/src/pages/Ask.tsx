import { ArrowUp, MessageCircleQuestionMark } from 'lucide-react';
import { useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react';
import { post, useAction } from '../api';
import { count, many, nameOf, time, words } from '../format';
import { didWhat } from '../plain';
import type { LogAnswer } from '../types';
import { AiText, Fault, Field, Message, More, Page, Person, Stamp, Table } from '../ui';

const EXAMPLES = [
  'Who accessed VIP accounts after 10 PM this week?',
  'What was ravi.teller refused yesterday?',
  'Which roles were granted this month?',
  'Who sent the largest number of transfers today?',
];

export function AskPage() {
  const [question, setQuestion] = useState('');
  const [answers, setAnswers] = useState<LogAnswer[]>([]);
  const [asked, setAsked] = useState('');
  const end = useRef<HTMLDivElement>(null);
  const ask = useAction((text: string) => post<LogAnswer>('/ai/logs/ask', { question: text }));

  useEffect(() => {
    if (ask.isPending || answers.length > 0) {
      end.current?.scrollIntoView?.({ block: 'nearest' });
    }
  }, [ask.isPending, answers]);

  function start(text: string) {
    if (text.length < 5 || ask.isPending) {
      return;
    }
    setAsked(text);
    setQuestion('');
    ask.mutate(text, {
      onSuccess: answer => setAnswers(all => [...all, answer]),
      onError: () => setQuestion(text), // nobody should have to type it again
    });
  }
  const submit = (event: FormEvent) => { event.preventDefault(); start(question.trim()); };
  function key(event: KeyboardEvent) {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      start(question.trim());
    }
  }

  return (
    <Page title="Ask the log" intro="Ask like you would ask a colleague. The AI searches the activity log for you."
      guide={[
        'Type a question in English. Say who, what or when, for example "yesterday" or "this week".',
        'Use the username of an employee, such as ravi.teller, not only the first name.',
        'Below every answer you can open the entries it is based on. Always check them: the AI can be wrong. Your questions are recorded.',
      ]}>
      <div className="chat">
        {answers.length === 0 && !ask.isPending && (
          <div className="chat-start">
            <MessageCircleQuestionMark aria-hidden />
            <h2>What do you want to know?</h2>
            <p className="note">Press an example to try it, or type your own question below.</p>
            <ul>{EXAMPLES.map(example => <li key={example}><button type="button" onClick={() => start(example)}>{example}</button></li>)}</ul>
          </div>
        )}
        {answers.map((answer, i) => <Answer key={i} answer={answer} />)}
        {ask.isPending && (
          <div role="status"><p className="question">{asked}</p><div className="thinking"><i /><i /><i />Searching the log. This takes a few seconds.</div></div>
        )}
        <Fault error={ask.error} />
        <div ref={end} />
        <form onSubmit={submit}>
          <Field label="Question">
            {props => <textarea {...props} rows={2} required minLength={5} maxLength={500} value={question} placeholder="Who opened customer C1003 this week?"
              onKeyDown={key} onChange={event => setQuestion(event.target.value)} />}
          </Field>
          <button className="primary" disabled={ask.isPending || question.trim().length < 5}>Ask<ArrowUp aria-hidden /></button>
        </form>
      </div>
    </Page>
  );
}

function Answer({ answer }: { answer: LogAnswer }) {
  const { result } = answer;
  const filters = Object.entries(answer.filters).filter(([name, value]) =>
    !['answerable', 'interpretation'].includes(name) && value !== '' && value !== null && value !== false && value !== 'ANY'
    && !(Array.isArray(value) && value.length === 0));
  return (
    <article>
      <p className="question">{answer.question}</p>
      {answer.answer ? <AiText>{answer.answer}</AiText>
        : <Message><p>The search worked, but the AI couldn't describe the result. You can see the entries below.</p></Message>}
      {result.total > 0 && (
        <div className="pair">
          <Bars title="By employee" values={result.byEmployee} />
          <Bars title="By action" values={result.byAction} name={action => { const did = didWhat(action); return did.charAt(0).toUpperCase() + did.slice(1); }} />
        </div>
      )}
      {result.events.length > 0 && (
        <More title={`See the ${many(result.total, 'entry', 'entries')} behind this answer`}>
          {result.total > result.events.length && <p className="note">The newest {result.events.length} are listed.</p>}
          <Table label="Matching entries" head={['When', 'Employee', 'What', 'ID', 'Branch', 'Result']}
            rows={result.events.map(event => ({ key: event.eventId, cells: [
              time(event.timestamp), <Person name={event.actor} />, didWhat(event.action), event.resourceId && <code>{event.resourceId}</code>,
              event.branch && words(event.branch), <Stamp of={event.outcome} />,
            ] }))} />
        </More>
      )}
      <More title="How did it search?">
        <p>{answer.interpretation}</p>
        <dl className="facts">
          {filters.map(([name, value]) => (
            <div key={name}><dt>{nameOf(name)}</dt>
              <dd>{value === true ? 'Yes' : Array.isArray(value) ? value.join(', ') : String(value).replace('T', ' ')}</dd></div>
          ))}
        </dl>
      </More>
    </article>
  );
}

function Bars({ title, values, name = text => text }: { title: string; values: Record<string, number>; name?: (key: string) => string }) {
  const all = Object.entries(values).sort((a, b) => b[1] - a[1]);
  const rows = all.slice(0, 6);
  const most = rows[0]?.[1] ?? 1;
  return all.length > 0 && (
    <section className="bars">
      <h3>{title}</h3>
      <dl>
        {rows.map(([key, value]) => (
          <div key={key}><dt>{name(key)}</dt><dd><span className="bar" style={{ width: `${(value / most) * 100}%` }} /><span>{count(value)}</span></dd></div>
        ))}
      </dl>
      {all.length > rows.length && <p className="small">and {all.length - rows.length} more</p>}
    </section>
  );
}
