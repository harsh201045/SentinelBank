import { useSyncExternalStore } from 'react';

export type Theme = 'light' | 'dark';
const KEY = 'sentinel.theme';
const system = window.matchMedia?.('(prefers-color-scheme: dark)');
const listeners = new Set<() => void>();

/** Until somebody chooses, the portal follows the computer. */
const current = (): Theme => {
  const chosen = document.documentElement.dataset.theme;
  return chosen === 'light' || chosen === 'dark' ? chosen : system?.matches ? 'dark' : 'light';
};

export function restoreTheme() {
  const saved = localStorage.getItem(KEY);
  if (saved === 'light' || saved === 'dark') {
    document.documentElement.dataset.theme = saved;
  }
}

export function switchTheme() {
  const theme = current() === 'dark' ? 'light' : 'dark';
  document.documentElement.dataset.theme = theme;
  localStorage.setItem(KEY, theme);
  listeners.forEach(listener => listener());
}

export function useTheme() {
  return useSyncExternalStore(listener => {
    listeners.add(listener);
    system?.addEventListener('change', listener);
    return () => {
      listeners.delete(listener);
      system?.removeEventListener('change', listener);
    };
  }, current);
}
