// The bank works in Indian time, whatever the laptop is set to
const ZONE = 'Asia/Kolkata';
const TIME = new Intl.DateTimeFormat('en-IN', {
  timeZone: ZONE, day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
});
const DAY = new Intl.DateTimeFormat('en-IN', { timeZone: ZONE, day: 'numeric', month: 'short', year: 'numeric' });
const MONEY = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' });

export const time = (instant: string | null) => (instant ? TIME.format(new Date(instant)) : '');
export const day = (instant: string) => DAY.format(new Date(instant));
export const money = (amount: number) => MONEY.format(amount);

/** Today in India, as an <input type="date"> wants it. */
export const today = () => new Intl.DateTimeFormat('en-CA', { timeZone: ZONE }).format(new Date());

/** The first or last moment of a day in India, as the API wants it. */
export const startOfDay = (date: string) => (date ? new Date(`${date}T00:00:00+05:30`).toISOString() : '');
export const endOfDay = (date: string) => (date ? new Date(`${date}T23:59:59.999+05:30`).toISOString() : '');

const SHORT_WORDS = new Set(['VIP', 'PII', 'AI', 'IP']);

/** "ACCESS_DENIED" -> "Access denied", "VIP_SNOOPING" -> "VIP snooping" */
export function words(code: string) {
  const text = code.split('_').map(word => (SHORT_WORDS.has(word) ? word : word.toLowerCase())).join(' ');
  return text.charAt(0).toUpperCase() + text.slice(1);
}
