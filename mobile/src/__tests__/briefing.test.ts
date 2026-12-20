import i18n from '../i18n';

import { dueStatus, prioritizeBriefing } from '../dashboard/briefing';
import { followUp } from '../test-utils/fixtures';
import { daysBetween, formatDateTime, formatLongDate } from '../utils/date';
import { reminderSignature } from '../notifications/useReminderSync';

jest.mock('../notifications/reconcile', () => ({ reconcileNotifications: jest.fn() }));

const TODAY = '2026-12-16'; // Wednesday

describe('due status', () => {
  it('counts whole days overdue', () => {
    expect(dueStatus(followUp({ dueDate: '2026-12-13' }), TODAY)).toEqual({ kind: 'overdue', days: 3 });
    expect(dueStatus(followUp({ dueDate: '2026-12-15' }), TODAY)).toEqual({ kind: 'overdue', days: 1 });
  });
  it('recognises today, tomorrow and later', () => {
    expect(dueStatus(followUp({ dueDate: TODAY }), TODAY).kind).toBe('today');
    expect(dueStatus(followUp({ dueDate: '2026-12-17' }), TODAY).kind).toBe('tomorrow');
    expect(dueStatus(followUp({ dueDate: '2026-12-18' }), TODAY).kind).toBe('later');
  });
  it('ignores closed items and missing dates', () => {
    expect(dueStatus(followUp({ dueDate: '2026-12-01', status: 'COMPLETED' }), TODAY).kind).toBe('none');
    expect(dueStatus(followUp({ dueDate: null }), TODAY).kind).toBe('none');
  });
  it('uses the Turkish wording the briefing shows', () => {
    expect(i18n.t('dashboard.overdueDays', { count: 3 })).toBe('3 gündür gecikmiş');
    expect(i18n.t('dashboard.dueToday')).toBe('Bugün tamamlanmalı');
    expect(i18n.t('dashboard.dueTomorrow')).toBe('Yarın tamamlanmalı');
  });
});

describe('briefing order', () => {
  it('puts critical items first, then the most overdue, and lists each item once', () => {
    const overdue1 = followUp({ id: 'o1', dueDate: '2026-12-15', overdue: true });
    const overdue3 = followUp({ id: 'o3', dueDate: '2026-12-13', overdue: true });
    const dueToday = followUp({ id: 't', dueDate: TODAY, priority: 'HIGH' });
    const dueTodayNormal = followUp({ id: 'tn', dueDate: TODAY });
    const criticalLater = followUp({ id: 'c', dueDate: '2026-12-20', priority: 'CRITICAL' });
    const criticalOverdue = followUp({ id: 'co', dueDate: '2026-12-14', priority: 'CRITICAL', overdue: true });
    const ordered = prioritizeBriefing({
      date: TODAY,
      overdue: [overdue1, overdue3, criticalOverdue],
      today: [dueTodayNormal, dueToday],
      critical: [criticalLater, criticalOverdue],
    });
    expect(ordered.map((f) => f.id)).toEqual(['co', 'c', 'o3', 'o1', 't', 'tn']);
  });
});

describe('capture date helpers', () => {
  it('counts days across month boundaries', () => {
    expect(daysBetween('2026-11-30', '2026-12-02')).toBe(2);
    expect(daysBetween('2026-12-16', '2026-12-13')).toBe(-3);
  });
  it('formats the confirmation date with the weekday', () => {
    expect(formatLongDate('2026-12-18', 'tr')).toBe('18 Aralık 2026, Cuma');
    expect(formatLongDate('2026-12-18', 'en')).toBe('18 December 2026, Friday');
    expect(formatLongDate(null, 'tr')).toBe('—');
  });
  it('shows a reminder in local wall-clock time', () => {
    const local = new Date(2026, 11, 17, 9, 0).toISOString();
    expect(formatDateTime(local, 'tr')).toBe('17 Aralık 2026, Perşembe 09:00');
  });
});

describe('reminder signature', () => {
  it('changes only when the set of reminders changes', () => {
    const a = reminderSignature(['2026-12-17T06:00:00Z', null, '2026-12-18T06:00:00Z']);
    expect(reminderSignature(['2026-12-18T06:00:00Z', '2026-12-17T06:00:00Z'])).toBe(a);
    expect(reminderSignature(['2026-12-17T06:00:00Z'])).not.toBe(a);
    expect(reminderSignature([null])).toBe('');
  });
});
