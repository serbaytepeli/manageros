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

/** Whole calendar days from `from` to `to` (negative when `to` is earlier). */
export function daysBetween(from: ISODate, to: ISODate): number {
  return Math.round((parseISODate(to).getTime() - parseISODate(from).getTime()) / 86_400_000);
}

const locale = (language: string) => (language === 'en' ? 'en-GB' : 'tr-TR');

/** "18 Aralık 2026, Cuma" / "18 December 2026, Friday": the date a voice capture resolved to. */
export function formatLongDate(value: ISODate | null | undefined, language: string): string {
  if (!value) {
    return '—';
  }
  const d = parseISODate(value);
  const date = d.toLocaleDateString(locale(language), { day: 'numeric', month: 'long', year: 'numeric' });
  const weekday = d.toLocaleDateString(locale(language), { weekday: 'long' });
  return `${date}, ${weekday}`;
}

/** Long date plus local wall-clock time of an instant, e.g. "17 Aralık 2026, Perşembe 09:00". */
export function formatDateTime(instant: string | null | undefined, language: string): string {
  if (!instant) {
    return '—';
  }
  const d = new Date(instant);
  return `${formatLongDate(toISODate(d), language)} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/** Local time of day, "14:05". */
export function formatTime(d: Date): string {
  return `${pad(d.getHours())}:${pad(d.getMinutes())}`;
}
