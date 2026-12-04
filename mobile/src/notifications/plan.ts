/**
 * Pure planning of local reminders. Content is always generic so nothing sensitive (names, titles)
 * ever appears on the lock screen, regardless of server-side notification preferences.
 */
export interface ReminderPrefs {
  briefingEnabled: boolean;
  briefingTime: string; // HH:mm[:ss]
  briefingWeekdays: string; // "1,2,3,4,5" with 1 = Monday
  weeklyReminderEnabled: boolean;
  weeklyReminderDay: number; // 1 = Monday … 7 = Sunday
  weeklyReminderTime: string;
}

export type PlannedReminder =
  | { kind: 'briefing' | 'weekly'; weekday: number; hour: number; minute: number }
  | { kind: 'followUp'; date: Date };

export function parseTime(value: string): { hour: number; minute: number } {
  const [h, m] = value.split(':').map((x) => parseInt(x, 10));
  return { hour: Number.isFinite(h) ? h : 8, minute: Number.isFinite(m) ? m : 0 };
}

/** ISO weekday (1 = Monday) to the expo-notifications weekly trigger weekday (1 = Sunday). */
export function toExpoWeekday(isoWeekday: number): number {
  return (isoWeekday % 7) + 1;
}

export function planReminders(prefs: ReminderPrefs, followUpReminders: (string | null)[], now: Date, horizonDays = 14): PlannedReminder[] {
  const out: PlannedReminder[] = [];
  if (prefs.briefingEnabled) {
    const { hour, minute } = parseTime(prefs.briefingTime);
    const days = new Set(prefs.briefingWeekdays.split(',').map((d) => parseInt(d, 10)).filter((d) => d >= 1 && d <= 7));
    for (const d of [...days].sort()) {
      out.push({ kind: 'briefing', weekday: toExpoWeekday(d), hour, minute });
    }
  }
  if (prefs.weeklyReminderEnabled) {
    const { hour, minute } = parseTime(prefs.weeklyReminderTime);
    out.push({ kind: 'weekly', weekday: toExpoWeekday(prefs.weeklyReminderDay), hour, minute });
  }
  const horizon = now.getTime() + horizonDays * 86_400_000;
  const seen = new Set<number>();
  for (const at of followUpReminders) {
    if (!at) {
      continue;
    }
    const date = new Date(at);
    const ts = date.getTime();
    // De-duplicate to the minute: several follow-ups at the same moment produce one generic alert.
    const minuteKey = Math.floor(ts / 60_000);
    if (Number.isNaN(ts) || ts <= now.getTime() || ts > horizon || seen.has(minuteKey)) {
      continue;
    }
    seen.add(minuteKey);
    out.push({ kind: 'followUp', date });
  }
  // iOS keeps at most 64 pending local notifications.
  return out.slice(0, 60);
}
