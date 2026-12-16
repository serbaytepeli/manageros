import { useQuery } from '@tanstack/react-query';
import { useEffect } from 'react';
import { AppState } from 'react-native';

import { followUpApi } from '../api/endpoints';
import { keys, usePreferences } from '../api/queries';
import { reconcileNotifications } from './reconcile';

/** Stable signature of what the local schedule depends on, so unrelated refetches do not reschedule. */
export function reminderSignature(reminders: (string | null)[]): string {
  return reminders.filter((r): r is string => !!r).sort().join('|');
}

/**
 * Keeps local notifications aligned with preferences and open follow-ups. The open follow-up list is a query
 * under the `followUps` key, so every write that calls invalidateRecords() (Smart Capture confirmation,
 * completion, rescheduling, deletion) refreshes it and the schedule is reconciled: completed or cancelled
 * follow-ups lose their reminder, moved ones get the new time.
 */
export function useReminderSync(enabled: boolean): void {
  const prefs = usePreferences();
  const open = useQuery({ queryKey: keys.followUps('OPEN_REMINDERS'), queryFn: followUpApi.open, enabled });
  const signature = open.data ? reminderSignature(open.data.map((f) => f.reminderAt)) : null;

  useEffect(() => {
    if (!enabled || !prefs.data || signature === null) {
      return;
    }
    const p = prefs.data;
    const reminders = signature ? signature.split('|') : [];
    void reconcileNotifications(p, reminders).catch(() => undefined);
  }, [enabled, prefs.data, signature]);

  useEffect(() => {
    if (!enabled) {
      return;
    }
    // Reminders that passed while the app was closed are dropped and the plan is rebuilt on every foreground.
    const sub = AppState.addEventListener('change', (s) => {
      if (s === 'active') {
        void open.refetch();
      }
    });
    return () => sub.remove();
  }, [enabled, open]);
}
