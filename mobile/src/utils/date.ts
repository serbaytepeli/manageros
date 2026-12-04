import type { ISODate } from '../api/types';

const pad = (n: number) => String(n).padStart(2, '0');

/** Local calendar date as yyyy-MM-dd (not UTC, so late-evening entries keep the right day). */
export function toISODate(d: Date): ISODate {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export function today(): ISODate {
  return toISODate(new Date());
}

export function parseISODate(value: ISODate): Date {
  const [y, m, d] = value.split('-').map(Number);
  return new Date(y, m - 1, d);
}

export function addDays(value: ISODate, days: number): ISODate {
  const d = parseISODate(value);
  d.setDate(d.getDate() + days);
  return toISODate(d);
}

/** Monday-based week containing the given date. */
export function weekRange(value: ISODate): { start: ISODate; end: ISODate } {
  const d = parseISODate(value);
  const offset = (d.getDay() + 6) % 7;
  const start = addDays(value, -offset);
  return { start, end: addDays(start, 6) };
}

export function isValidISODate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) {
    return false;
  }
  const d = parseISODate(value);
  return toISODate(d) === value;
}

export function formatDate(value: ISODate | null | undefined, language: string): string {
  if (!value) {
    return '—';
  }
  const d = value.length > 10 ? new Date(value) : parseISODate(value);
  return d.toLocaleDateString(language === 'en' ? 'en-GB' : 'tr-TR', { day: 'numeric', month: 'short', year: 'numeric' });
}

export function monthsAgo(value: ISODate, months: number): ISODate {
  const d = parseISODate(value);
  d.setMonth(d.getMonth() - months);
  return toISODate(d);
}
