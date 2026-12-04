import { ApiError, NetworkError, ProblemDetail } from './errors';

export type Query = Record<string, string | number | boolean | null | undefined>;

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE';
  query?: Query;
  body?: unknown;
  /** Multipart body; mutually exclusive with body. */
  form?: FormData;
  idempotencyKey?: string;
  /** Skip the Authorization header and refresh logic (login, register, refresh). */
  anonymous?: boolean;
  signal?: AbortSignal;
}

export interface HttpClientDeps {
  baseUrl: () => string;
  getAccessToken: () => string | null;
  /** Obtains a fresh access token; resolves null when the session cannot be renewed. */
  refreshAccessToken: () => Promise<string | null>;
  onSessionExpired: () => void;
  language: () => string;
  fetchImpl?: typeof fetch;
}

export function buildUrl(base: string, path: string, query?: Query): string {
  const qs = Object.entries(query ?? {})
    .filter(([, v]) => v !== undefined && v !== null && v !== '')
    .map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(String(v))}`)
    .join('&');
  return `${base}${path}${qs ? `?${qs}` : ''}`;
}

async function parseProblem(response: Response): Promise<ProblemDetail | null> {
  try {
    const text = await response.text();
    return text ? (JSON.parse(text) as ProblemDetail) : null;
  } catch {
    return null;
  }
}

export function createHttpClient(deps: HttpClientDeps) {
  const doFetch = deps.fetchImpl ?? fetch;
  let refreshing: Promise<string | null> | null = null;

  // Concurrent 401s share one refresh call so the rotated refresh token is not reused.
  function refreshOnce(): Promise<string | null> {
    if (!refreshing) {
      refreshing = deps.refreshAccessToken().finally(() => {
        refreshing = null;
      });
    }
    return refreshing;
  }

  async function send(path: string, opts: RequestOptions, token: string | null): Promise<Response> {
    const headers: Record<string, string> = {
      Accept: 'application/json, application/problem+json',
      'Accept-Language': deps.language(),
    };
    let body: BodyInit | undefined;
    if (opts.form) {
      body = opts.form;
    } else if (opts.body !== undefined) {
      headers['Content-Type'] = 'application/json';
      body = JSON.stringify(opts.body);
    }
    if (token && !opts.anonymous) {
      headers.Authorization = `Bearer ${token}`;
    }
    if (opts.idempotencyKey) {
      headers['Idempotency-Key'] = opts.idempotencyKey;
    }
    const base = deps.baseUrl();
    try {
      return await doFetch(buildUrl(base, path, opts.query), {
        method: opts.method ?? 'GET',
        headers,
        body,
        signal: opts.signal,
      });
    } catch (e) {
      if (e instanceof Error && e.name === 'AbortError') {
        throw e;
      }
      throw new NetworkError(base);
    }
  }

  async function request<T>(path: string, opts: RequestOptions = {}): Promise<T> {
    let response = await send(path, opts, deps.getAccessToken());
    if (response.status === 401 && !opts.anonymous) {
      const renewed = await refreshOnce();
      if (!renewed) {
        deps.onSessionExpired();
        throw new ApiError(401, await parseProblem(response));
      }
      response = await send(path, opts, renewed);
      if (response.status === 401) {
        deps.onSessionExpired();
      }
    }
    if (!response.ok) {
      throw new ApiError(response.status, await parseProblem(response));
    }
    if (response.status === 204) {
      return undefined as T;
    }
    const text = await response.text();
    return (text ? JSON.parse(text) : undefined) as T;
  }

  return { request };
}

export type HttpClient = ReturnType<typeof createHttpClient>;
