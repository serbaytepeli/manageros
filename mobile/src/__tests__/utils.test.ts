import { isLoopbackUrl, resolveApiBaseUrl } from '../config/env';
import { shouldRelock } from '../stores/lock';
import { addDays, isValidISODate, monthsAgo, toISODate, weekRange } from '../utils/date';
import { parseTags } from '../utils/tags';
import { blankToNull } from '../components/form';

describe('date utils', () => {
  it('formats local dates without UTC shifting', () => {
    expect(toISODate(new Date(2026, 11, 4, 23, 59))).toBe('2026-12-04');
  });
  it('adds days across month and year boundaries', () => {
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01');
    expect(addDays('2026-03-01', -1)).toBe('2026-02-28');
  });
  it('computes Monday-based weeks', () => {
    expect(weekRange('2026-12-06')).toEqual({ start: '2026-11-30', end: '2026-12-06' });
    expect(weekRange('2026-11-30')).toEqual({ start: '2026-11-30', end: '2026-12-06' });
  });
  it('validates ISO dates strictly', () => {
    expect(isValidISODate('2026-02-29')).toBe(false);
    expect(isValidISODate('2028-02-29')).toBe(true);
    expect(isValidISODate('04.12.2026')).toBe(false);
  });
  it('subtracts months', () => {
    expect(monthsAgo('2026-12-04', 3)).toBe('2026-09-04');
  });
});

describe('API base URL', () => {
  it('prefers the env value and trims trailing slashes', () => {
    expect(resolveApiBaseUrl('http://192.168.1.20:8080/', 'http://other')).toBe('http://192.168.1.20:8080');
  });
  it('falls back to app config extra, then localhost', () => {
    expect(resolveApiBaseUrl(undefined, 'http://10.0.0.5:8080')).toBe('http://10.0.0.5:8080');
    expect(resolveApiBaseUrl('', null)).toBe('http://localhost:8080');
  });
  it('detects loopback addresses that a physical phone cannot reach', () => {
    expect(isLoopbackUrl('http://localhost:8080')).toBe(true);
    expect(isLoopbackUrl('http://127.0.0.1:8080')).toBe(true);
    expect(isLoopbackUrl('http://192.168.1.20:8080')).toBe(false);
  });
});

describe('app lock', () => {
  it('relocks only after the grace period', () => {
    expect(shouldRelock(null, 1_000_000)).toBe(false);
    expect(shouldRelock(1_000_000, 1_030_000)).toBe(false);
    expect(shouldRelock(1_000_000, 1_060_000)).toBe(true);
  });
});

describe('misc', () => {
  it('parses tags with limits', () => {
    expect(parseTags(' ai, platform ,ai,, ')).toEqual(['ai', 'platform']);
    expect(parseTags(Array.from({ length: 20 }, (_, i) => `t${i}`).join(','))).toHaveLength(15);
  });
  it('converts blank strings to null and trims others', () => {
    expect(blankToNull({ a: '  ', b: ' x ', c: 1, d: null })).toEqual({ a: null, b: 'x', c: 1, d: null });
  });
});
