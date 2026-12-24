import { expect, test } from 'vitest';
import { endOfDay, money, startOfDay, time, words } from './format';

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
