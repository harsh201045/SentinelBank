import { expect, test } from 'vitest';
import { ago, amountInWords, endOfDay, greeting, money, startOfDay, time, words } from './format';
import { period } from './pages/Compliance';
import { withRoleNames } from './plain';

test('Indian time, whatever the laptop is set to', () => {
  expect(time('2026-12-24T18:45:00Z')).toMatch(/25 Dec.*00:15/);
  expect(startOfDay('2026-12-24')).toBe('2026-12-23T18:30:00.000Z');
  expect(endOfDay('2026-12-24')).toBe('2026-12-24T18:29:59.999Z');
});

test('Indian money', () => expect(money(1234567.5)).toBe('₹12,34,567.50'));

test('codes as words', () => {
  expect(words('ACCESS_DENIED')).toBe('Access denied');
  expect(words('REVEAL_PII')).toBe('Reveal PII');
});

test('amounts in words, so a zero too many is noticed', () => {
  expect(amountInWords(300000)).toBe('3 lakh rupees');
  expect(amountInWords(1234567.5)).toBe('12 lakh 34 thousand 567 rupees 50 paise');
  expect(amountInWords(20000000)).toBe('2 crore rupees');
  expect(amountInWords(1)).toBe('1 rupee');
  expect(amountInWords(0.29)).toBe('29 paise');
  expect(amountInWords(NaN)).toBe('');
});

test('how long ago', () => {
  const now = Date.parse('2026-12-24T12:00:00Z');
  expect(ago('2026-12-24T12:00:05Z', now)).toBe('just now');
  expect(ago('2026-12-24T11:59:00Z', now)).toBe('1 minute ago');
  expect(ago('2026-12-24T09:30:00Z', now)).toBe('2 hours ago');
  expect(ago('2026-12-22T09:30:00Z', now)).toMatch(/22 Dec/);
});

test('the greeting fits the time in India', () => {
  expect(greeting(new Date('2026-12-24T03:00:00Z'))).toBe('Good morning');
  expect(greeting(new Date('2026-12-24T19:00:00Z'))).toBe('Good evening');
});

test('report periods', () => {
  expect(period('THIS', '2026-12-25')).toEqual({ from: '2026-12-01', to: '2026-12-25' });
  expect(period('LAST', '2026-01-15')).toEqual({ from: '2025-12-01', to: '2025-12-31' });
  expect(period('LAST', '2028-03-31')).toEqual({ from: '2028-02-01', to: '2028-02-29' });
  expect(period('YEAR', '2026-12-25')).toEqual({ from: '2026-01-01', to: '2026-12-25' });
});

test('role codes in texts become names', () =>
  expect(withRoleNames('Has TELLER and BRANCH_MANAGER, seen by AI')).toBe('Has Teller and Branch manager, seen by AI'));
