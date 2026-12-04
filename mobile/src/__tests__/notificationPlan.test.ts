import { parseTime, planReminders, ReminderPrefs, toExpoWeekday } from '../notifications/plan';

const prefs: ReminderPrefs = {
  briefingEnabled: true,
  briefingTime: '08:30:00',
  briefingWeekdays: '1,2,3,4,5',
  weeklyReminderEnabled: true,
  weeklyReminderDay: 5,
  weeklyReminderTime: '16:00',
};
const now = new Date('2026-12-04T09:00:00Z');

describe('notification planning', () => {
  it('converts ISO weekdays to expo weekdays (1 = Sunday)', () => {
    expect(toExpoWeekday(1)).toBe(2);
    expect(toExpoWeekday(6)).toBe(7);
    expect(toExpoWeekday(7)).toBe(1);
  });

  it('parses times with and without seconds', () => {
    expect(parseTime('08:30:00')).toEqual({ hour: 8, minute: 30 });
    expect(parseTime('16:05')).toEqual({ hour: 16, minute: 5 });
    expect(parseTime('garbage')).toEqual({ hour: 8, minute: 0 });
  });

  it('plans weekday briefings and the weekly reminder', () => {
    const plan = planReminders(prefs, [], now);
    expect(plan.filter((p) => p.kind === 'briefing')).toHaveLength(5);
    expect(plan.find((p) => p.kind === 'weekly')).toEqual({ kind: 'weekly', weekday: 6, hour: 16, minute: 0 });
  });

  it('skips disabled reminders', () => {
    expect(planReminders({ ...prefs, briefingEnabled: false, weeklyReminderEnabled: false }, [], now)).toEqual([]);
  });

  it('keeps only future follow-up reminders inside the horizon and de-duplicates per minute', () => {
    const plan = planReminders({ ...prefs, briefingEnabled: false, weeklyReminderEnabled: false }, [
      '2026-12-03T09:00:00Z', // past
      '2026-12-05T10:00:00Z',
      '2026-12-05T10:00:30Z', // same minute
      '2027-02-01T10:00:00Z', // beyond horizon
      null,
      'not-a-date',
    ], now);
    expect(plan).toEqual([{ kind: 'followUp', date: new Date('2026-12-05T10:00:00Z') }]);
  });

  it('never exceeds the iOS pending-notification budget', () => {
    const many = Array.from({ length: 200 }, (_, i) => new Date(now.getTime() + (i + 1) * 3_600_000).toISOString());
    expect(planReminders(prefs, many, now).length).toBeLessThanOrEqual(60);
  });
});
