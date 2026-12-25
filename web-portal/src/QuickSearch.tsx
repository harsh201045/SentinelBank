import { ArrowRight, CircleQuestionMark, LogOut, Moon, Search, UserRound, type LucideIcon } from 'lucide-react';
import { useEffect, useRef, useState, type KeyboardEvent } from 'react';
import { useNavigate } from 'react-router';
import { hasAny, logout, useSession } from './auth';
import { PLACES, SECURITY } from './navigation';
import { switchTheme } from './theme';

interface Item { name: string; explain: string; icon: LucideIcon; search: string; run: () => void }

/** For people who know what they want, but not where it is. Opens with Ctrl+K. */
export function QuickSearch({ onClose }: { onClose: () => void }) {
  const session = useSession();
  const navigate = useNavigate();
  const dialog = useRef<HTMLDialogElement>(null);
  const list = useRef<HTMLUListElement>(null);
  const [text, setText] = useState('');
  const [chosen, setChosen] = useState(0);

  useEffect(() => {
    if (!dialog.current!.open) {
      dialog.current!.showModal();
    }
  }, []);
  useEffect(() => {
    list.current?.children[chosen]?.scrollIntoView?.({ block: 'nearest' });
  }, [chosen]);

  const mine = PLACES.filter(place => hasAny(session, place.roles));
  const items: Item[] = [
    ...mine.map(place => ({ name: place.task, explain: `${place.name}. ${place.explain}`, icon: place.icon,
      search: `${place.name} ${place.search ?? ''}`, run: () => navigate(place.path) })),
    { name: 'Get help', explain: 'What you can do here, and what the words mean.', icon: CircleQuestionMark, search: 'guide explain meaning words', run: () => navigate('/help') },
    { name: 'Switch between light and dark', explain: 'Dark is easier on the eyes at night.', icon: Moon, search: 'theme color mode', run: switchTheme },
    { name: 'Sign out', explain: 'Always do this before you leave the computer.', icon: LogOut, search: 'logout exit leave', run: logout },
  ];

  const typed = text.trim();
  const parts = typed.toLowerCase().split(/\s+/);
  const found = items.filter(item => parts.every(part => `${item.name} ${item.explain} ${item.search}`.toLowerCase().includes(part)));
  const customer = /^c\d{4,}$/i.test(typed) && mine.some(place => place.path === '/customers');
  if (customer) {
    found.unshift({ name: `Open customer ${typed.toUpperCase()}`, explain: 'This is recorded, like every look at a customer.', icon: UserRound, search: '',
      run: () => navigate(`/customers/${typed.toUpperCase()}`) });
  }
  if (/^[a-z0-9_-]+\.[a-z0-9._-]+$/i.test(typed) && hasAny(session, SECURITY)) {
    found.unshift({ name: `See the risk of ${typed.toLowerCase()}`, explain: 'Risk score and evidence of this employee.', icon: UserRound, search: '',
      run: () => navigate(`/employees/${typed.toLowerCase()}`) });
  }

  function run(item: Item | undefined) {
    if (item) {
      onClose();
      item.run();
    }
  }

  function key(event: KeyboardEvent) {
    const step = { ArrowDown: 1, ArrowUp: -1 }[event.key];
    if (step && found.length > 0) {
      event.preventDefault();
      setChosen((chosen + step + found.length) % found.length);
    } else if (event.key === 'Enter') {
      event.preventDefault();
      run(found[chosen]);
    }
  }

  return (
    <dialog ref={dialog} className="quick" aria-label="Quick search" onClose={onClose}
      onClick={event => event.target === dialog.current && onClose()}>
      <div className="quick-input">
        <Search aria-hidden />
        <input autoFocus role="combobox" aria-expanded aria-controls="quick-list" aria-label="What do you want to do?" autoComplete="off"
          aria-activedescendant={found[chosen] ? `quick-${chosen}` : undefined}
          placeholder={`What do you want to do? Try "${hasAny(session, SECURITY) ? 'incident' : mine.some(p => p.path === '/transfers') ? 'send money' : 'role'}"`}
          value={text} onChange={event => { setText(event.target.value); setChosen(0); }} onKeyDown={key} />
        <kbd>Esc</kbd>
      </div>
      {found.length === 0 ? <p className="note">Nothing fits "{typed}". Try another word, or open Help.</p> : (
        <ul id="quick-list" role="listbox" aria-label="Suggestions" ref={list}>
          {found.map((item, i) => (
            <li key={item.name} id={`quick-${i}`} role="option" aria-selected={i === chosen}
              onMouseMove={() => i !== chosen && setChosen(i)} onClick={() => run(item)}>
              <item.icon aria-hidden /><span><strong>{item.name}</strong><span className="small">{item.explain}</span></span><ArrowRight aria-hidden />
            </li>
          ))}
        </ul>
      )}
    </dialog>
  );
}
