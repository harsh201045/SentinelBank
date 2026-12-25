import { ArrowRight } from 'lucide-react';
import { useState } from 'react';
import { Link } from 'react-router';
import { hasAny, useSession } from '../auth';
import { PLACES } from '../navigation';
import { GLOSSARY, roleName, ROLES } from '../plain';
import { Empty, Field, Page, Panel } from '../ui';

export function HelpPage() {
  const session = useSession();
  const [text, setText] = useState('');
  const roles = session.roles.filter(role => role in ROLES && (role !== 'EMPLOYEE' || session.roles.filter(r => r in ROLES).length === 1));
  const places = PLACES.filter(place => place.path !== '/' && hasAny(session, place.roles));
  const entries = GLOSSARY.filter(entry => (!entry.for || hasAny(session, entry.for))
    && `${entry.word} ${entry.means}`.toLowerCase().includes(text.trim().toLowerCase()));

  return (
    <Page title="Help" intro="What you can do here, and what the words mean.">
      <div className="columns">
        <div>
          <Panel title="What you can do" note={roles.map(role => `${roleName(role)}: ${ROLES[role].does}`).join(' ')}>
            <ul className="links">
              {places.map(place => (
                <li key={place.path}><Link to={place.path}><place.icon aria-hidden />
                  <span><strong>{place.task}</strong><span className="small">{place.explain}</span></span><ArrowRight aria-hidden /></Link></li>
              ))}
            </ul>
          </Panel>
          <Panel title="What is recorded about me?">
            <p>The bank must be able to show who saw or changed something. So the system writes down when you open customers, send money,
              ask for roles, approve something or read the activity log.</p>
            <p>That is normal and nothing to worry about. It only stands out when somebody opens very many customers, works at night,
              or tries things that aren't part of their role. Even if the system blocks someone automatically, a person reviews the case.</p>
          </Panel>
        </div>
        <div>
          <Panel title="What do the words mean?">
            <Field label="Find a word">{props => <input {...props} type="search" value={text} onChange={event => setText(event.target.value)} />}</Field>
            {entries.length === 0 ? <Empty title="No such word">Ask a colleague, or try a shorter word.</Empty> : (
              <dl className="glossary">{entries.map(entry => <div key={entry.word}><dt>{entry.word}</dt><dd>{entry.means}</dd></div>)}</dl>
            )}
          </Panel>
          <Panel title="Faster with the keyboard">
            <p><kbd>Ctrl</kbd> <kbd>K</kbd> opens the quick search on every page. Type what you want to do, then press <kbd>Enter</kbd>.</p>
          </Panel>
        </div>
      </div>
    </Page>
  );
}
