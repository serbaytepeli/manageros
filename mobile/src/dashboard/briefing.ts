import type { Briefing, FollowUp, ISODate, Priority } from '../api/types';
import { daysBetween } from '../utils/date';

export type DueStatus =
  | { kind: 'overdue'; days: number }
  | { kind: 'today' }
  | { kind: 'tomorrow' }
  | { kind: 'later' }
  | { kind: 'none' };

/** How a deadline relates to `today` (the server's date in the manager's time zone). */
export function dueStatus(item: Pick<FollowUp, 'dueDate' | 'status'>, today: ISODate): DueStatus {
  if (!item.dueDate || item.status === 'COMPLETED' || item.status === 'CANCELLED') {
    return { kind: 'none' };
  }
  const diff = daysBetween(today, item.dueDate);
  if (diff < 0) {
    return { kind: 'overdue', days: -diff };
  }
  if (diff === 0) {
    return { kind: 'today' };
  }
  return diff === 1 ? { kind: 'tomorrow' } : { kind: 'later' };
}

const PRIORITY_RANK: Record<Priority, number> = { CRITICAL: 0, HIGH: 1, NORMAL: 2 };

function urgency(s: DueStatus): number {
  switch (s.kind) {
    case 'overdue':
      return -s.days; // more days overdue first
    case 'today':
      return 1;
    case 'tomorrow':
      return 2;
    case 'later':
      return 3;
    default:
      return 4;
  }
}

/**
 * The briefing's action list: overdue, due-today and critical follow-ups, each once, critical items first and
 * then by urgency (most overdue first, then today, tomorrow, later), then high before normal priority.
 */
export function prioritizeBriefing(b: Pick<Briefing, 'date' | 'overdue' | 'today' | 'critical'>): FollowUp[] {
  const seen = new Map<string, FollowUp>();
  for (const f of [...b.overdue, ...b.today, ...b.critical]) {
    if (!seen.has(f.id)) {
      seen.set(f.id, f);
    }
  }
  const key = (f: FollowUp) => {
    const critical = f.priority === 'CRITICAL' ? 0 : 1;
    return [critical, urgency(dueStatus(f, b.date)), PRIORITY_RANK[f.priority] ?? 2, f.dueDate ?? '9999-12-31'] as const;
  };
  return [...seen.values()].sort((x, y) => {
    const a = key(x);
    const c = key(y);
    for (let i = 0; i < a.length; i++) {
      if (a[i] < c[i]) {
        return -1;
      }
      if (a[i] > c[i]) {
        return 1;
      }
    }
    return 0;
  });
}
