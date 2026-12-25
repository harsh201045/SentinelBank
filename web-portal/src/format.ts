// The bank works in Indian time, whatever the laptop is set to
const ZONE = 'Asia/Kolkata';
const TIME = new Intl.DateTimeFormat('en-IN', {
  timeZone: ZONE, day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
});
const DAY = new Intl.DateTimeFormat('en-IN', { timeZone: ZONE, day: 'numeric', month: 'short', year: 'numeric' });
const LONG_DAY = new Intl.DateTimeFormat('en-IN', { timeZone: ZONE, weekday: 'long', day: 'numeric', month: 'long' });
const HOUR = new Intl.DateTimeFormat('en-GB', { timeZone: ZONE, hour: 'numeric', hourCycle: 'h23' });
const MONEY = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' });

export const time = (instant: string | null) => (instant ? TIME.format(new Date(instant)) : '');
export const day = (instant: string) => DAY.format(new Date(instant));
export const longDay = (date: Date) => LONG_DAY.format(date);
export const money = (amount: number) => MONEY.format(amount);
export const count = (amount: number) => amount.toLocaleString('en-IN');

/** "1 role", "3 roles" */
export const many = (amount: number, one: string, more = one + 's') => `${count(amount)} ${amount === 1 ? one : more}`;

/** "5 minutes ago". Older than a day: the date. */
export function ago(instant: string, now = Date.now()) {
  const minutes = Math.floor((now - Date.parse(instant)) / 60_000);
  return minutes < 1 ? 'just now' : minutes < 60 ? `${many(minutes, 'minute')} ago`
    : minutes < 24 * 60 ? `${many(Math.floor(minutes / 60), 'hour')} ago` : time(instant);
}

export function greeting(now = new Date()) {
  const hour = Number(HOUR.format(now));
  return hour >= 4 && hour < 12 ? 'Good morning' : hour >= 12 && hour < 17 ? 'Good afternoon' : 'Good evening';
}

/** 1234567.5 -> "12 lakh 34 thousand 567 rupees 50 paise". One zero too many is easy to miss in digits. */
export function amountInWords(amount: number) {
  let paise = Math.round(amount * 100);
  if (!Number.isSafeInteger(paise) || paise <= 0) {
    return '';
  }
  const parts: string[] = [];
  for (const [size, name] of [[1e9, 'crore'], [1e7, 'lakh'], [1e5, 'thousand']] as const) {
    if (paise >= size) {
      parts.push(`${count(Math.floor(paise / size))} ${name}`);
      paise %= size;
    }
  }
  const rupees = Math.floor(paise / 100);
  if (rupees > 0) {
    parts.push(String(rupees));
  }
  if (parts.length > 0) {
    parts.push(parts.length === 1 && rupees === 1 ? 'rupee' : 'rupees');
  }
  if (paise % 100 > 0) {
    parts.push(`${paise % 100} paise`);
  }
  return parts.join(' ');
}

/** Today in India, as an <input type="date"> wants it. */
export const today = () => dateInput(new Date());
export const daysAgo = (days: number) => dateInput(new Date(Date.now() - days * 24 * 60 * 60 * 1000));
const dateInput = (date: Date) => new Intl.DateTimeFormat('en-CA', { timeZone: ZONE }).format(date);

/** The first or last moment of a day in India, as the API wants it. */
export const startOfDay = (date: string) => (date ? new Date(`${date}T00:00:00+05:30`).toISOString() : '');
export const endOfDay = (date: string) => (date ? new Date(`${date}T23:59:59.999+05:30`).toISOString() : '');

const SHORT_WORDS = new Set(['VIP', 'PII', 'AI', 'IP']);

/** "ACCESS_DENIED" -> "Access denied", "VIP_SNOOPING" -> "VIP snooping" */
export function words(code: string) {
  const text = code.split('_').map(word => (SHORT_WORDS.has(word) ? word : word.toLowerCase())).join(' ');
  return text.charAt(0).toUpperCase() + text.slice(1);
}
/** "sentAmount" -> "Sent amount" */
export const nameOf = (key: string) => words(key.replace(/([A-Z])/g, '_$1').toUpperCase());
