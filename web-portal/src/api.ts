import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useSyncExternalStore } from 'react';
import { freshToken } from './auth';

export class ApiError extends Error {
  constructor(readonly status: number, readonly code: string, message: string, readonly correlationId?: string) {
    super(message);
  }
}

// Threat detection can block an employee at any moment. Then every request fails, so the whole portal must know.
let suspended = false;
const listeners = new Set<() => void>();

function setSuspended(value: boolean) {
  if (suspended !== value) {
    suspended = value;
    listeners.forEach(listener => listener());
  }
}

export function useSuspended() {
  return useSyncExternalStore(
    listener => {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    () => suspended,
  );
}

interface Options {
  method?: 'GET' | 'POST';
  body?: unknown;
  headers?: Record<string, string>;
}

export async function send(path: string, { method = 'GET', body, headers }: Options = {}): Promise<Response> {
  const token = await freshToken();
  let response: Response;
  try {
    response = await fetch('/api' + path, {
      method,
      headers: {
        Authorization: `Bearer ${token}`,
        ...(body !== undefined && { 'Content-Type': 'application/json' }),
        ...headers,
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, 'offline', 'No connection to the server. Check your network and try again.');
  }
  if (!response.ok) {
    const error = await readError(response);
    if (error.code === 'access_suspended') {
      setSuspended(true);
    }
    throw error;
  }
  setSuspended(false);
  return response;
}

/** Our services answer with {error, message, correlationId}. The gateway and the proxy have pages of their own. */
async function readError(response: Response): Promise<ApiError> {
  const body = await response.json().catch(() => null);
  const correlationId = body?.correlationId ?? response.headers.get('X-Correlation-ID') ?? undefined;
  if (typeof body?.message === 'string' && body.message) {
    return new ApiError(response.status, body.error ?? 'error', body.message, correlationId);
  }
  const message =
    response.status === 429 ? 'Too many requests in a short time. Wait a few seconds and try again.'
    : response.status >= 500 && body === null ? "The API gateway can't be reached. Check that it is running."
    : response.status >= 500 ? "This part of the system isn't running right now. Try again in a minute."
    : `The request failed (${response.status}).`;
  return new ApiError(response.status, 'error', message, correlationId);
}

export async function request<T>(path: string, options?: Options): Promise<T> {
  const response = await send(path, options);
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

/** Leaves out empty filters. */
export function withParams(path: string, params: Record<string, string | number | undefined>) {
  const query = new URLSearchParams();
  for (const [name, value] of Object.entries(params)) {
    if (value !== undefined && value !== '') {
      query.set(name, String(value));
    }
  }
  return query.size ? `${path}?${query}` : path;
}

export function useGet<T>(path: string, enabled = true) {
  return useQuery<T, Error>({ queryKey: [path], queryFn: () => request<T>(path), enabled });
}

/** A click that only reads. It reloads nothing: an extra look at customers would be recorded as one more. */
export function useAction<T, V = void>(action: (value: V) => Promise<T>) {
  return useMutation<T, Error, V>({ mutationFn: action });
}

/** Changes something, then reloads what is on the screen. */
export function useSend<T, V = void>(send: (value: V) => Promise<T>) {
  const queries = useQueryClient();
  return useMutation<T, Error, V>({ mutationFn: send, onSuccess: () => { void queries.invalidateQueries(); } });
}

export function post<T>(path: string, body?: unknown, headers?: Record<string, string>) {
  return request<T>(path, { method: 'POST', body, headers });
}
