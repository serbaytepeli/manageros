import { ApiError, NetworkError } from '../api/errors';
import { buildUrl, createHttpClient } from '../api/http';

function json(status: number, body: unknown): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

function setup(responses: (() => Response | Promise<Response>)[], opts: { refresh?: () => Promise<string | null> } = {}) {
  const calls: { url: string; init: RequestInit }[] = [];
  let token: string | null = 'access-1';
  const expired = jest.fn();
  const fetchImpl = jest.fn(async (url: string, init: RequestInit) => {
    calls.push({ url, init });
    const next = responses.shift();
    if (!next) {
      throw new Error('unexpected request');
    }
    return next();
  }) as unknown as typeof fetch;
  const refresh = jest.fn(opts.refresh ?? (async () => {
    token = 'access-2';
    return token;
  }));
  const client = createHttpClient({
    baseUrl: () => 'http://api.test',
    getAccessToken: () => token,
    refreshAccessToken: refresh,
    onSessionExpired: expired,
    language: () => 'tr',
    fetchImpl,
  });
  return { client, calls, expired, refresh };
}

const headersOf = (init: RequestInit) => init.headers as Record<string, string>;

describe('buildUrl', () => {
  it('encodes query values and drops empty ones', () => {
    expect(buildUrl('http://h', '/x', { a: 'b c', n: 0, e: '', u: undefined, z: null, t: true }))
      .toBe('http://h/x?a=b%20c&n=0&t=true');
  });

  it('returns the bare path without a query', () => {
    expect(buildUrl('http://h', '/x')).toBe('http://h/x');
  });
});

describe('http client', () => {
  it('sends bearer token, language and idempotency key', async () => {
    const { client, calls } = setup([() => json(200, { ok: true })]);
    const result = await client.request<{ ok: boolean }>('/api/v1/x', { method: 'POST', body: { a: 1 }, idempotencyKey: 'k-1' });
    expect(result).toEqual({ ok: true });
    const h = headersOf(calls[0].init);
    expect(h.Authorization).toBe('Bearer access-1');
    expect(h['Accept-Language']).toBe('tr');
    expect(h['Idempotency-Key']).toBe('k-1');
    expect(h['Content-Type']).toBe('application/json');
    expect(calls[0].init.body).toBe('{"a":1}');
  });

  it('omits the Authorization header for anonymous calls', async () => {
    const { client, calls } = setup([() => json(200, {})]);
    await client.request('/api/v1/auth/login', { method: 'POST', body: {}, anonymous: true });
    expect(headersOf(calls[0].init).Authorization).toBeUndefined();
  });

  it('refreshes once on 401 and retries with the new token', async () => {
    const { client, calls, refresh } = setup([() => json(401, { code: 'unauthenticated' }), () => json(200, { v: 2 })]);
    await expect(client.request('/api/v1/x')).resolves.toEqual({ v: 2 });
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(headersOf(calls[1].init).Authorization).toBe('Bearer access-2');
  });

  it('shares a single refresh between concurrent 401 responses', async () => {
    let release: (v: string) => void = () => undefined;
    const pending = new Promise<string>((r) => { release = r; });
    const { client, refresh } = setup(
      [() => json(401, {}), () => json(401, {}), () => json(200, { a: 1 }), () => json(200, { b: 2 })],
      { refresh: () => pending },
    );
    const p1 = client.request('/a');
    const p2 = client.request('/b');
    await new Promise((r) => setTimeout(r, 0));
    release('access-2');
    await Promise.all([p1, p2]);
    expect(refresh).toHaveBeenCalledTimes(1);
  });

  it('ends the session when refresh fails', async () => {
    const { client, expired } = setup([() => json(401, { code: 'unauthenticated' })], { refresh: async () => null });
    await expect(client.request('/x')).rejects.toMatchObject({ status: 401, code: 'unauthenticated' });
    expect(expired).toHaveBeenCalledTimes(1);
  });

  it('maps problem details to ApiError with code and field errors', async () => {
    const { client } = setup([() => json(400, { code: 'validation-failed', detail: 'bad', errors: [{ field: 'title', message: 'required' }] })]);
    const err = (await client.request('/x').catch((e: unknown) => e)) as ApiError;
    expect(err).toBeInstanceOf(ApiError);
    expect(err.code).toBe('validation-failed');
    expect(err.fieldErrors).toEqual([{ field: 'title', message: 'required' }]);
  });

  it('falls back to an http-status code when the body is not JSON', async () => {
    const { client } = setup([() => new Response('oops', { status: 502 })]);
    await expect(client.request('/x')).rejects.toMatchObject({ code: 'http-502', status: 502 });
  });

  it('wraps connection failures in NetworkError', async () => {
    const { client } = setup([() => { throw new TypeError('Network request failed'); }]);
    const err = (await client.request('/x').catch((e: unknown) => e)) as ApiError;
    expect(err).toBeInstanceOf(NetworkError);
    expect(err.code).toBe('network-error');
  });

  it('returns undefined for 204 responses', async () => {
    const { client } = setup([() => new Response(null, { status: 204 })]);
    await expect(client.request('/x', { method: 'DELETE' })).resolves.toBeUndefined();
  });
});
