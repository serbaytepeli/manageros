import { useEffect } from 'react';
import { AppState } from 'react-native';

import { followUpApi } from '../api/endpoints';
import { usePreferences } from '../api/queries';
import { reconcileNotifications } from './reconcile';

/** Keeps local notifications aligned with preferences and open follow-ups. */
export function useReminderSync(enabled: boolean): void {
  const prefs = usePreferences();

  useEffect(() => {
    if (!enabled || !prefs.data) {
      return;
    }
    const p = prefs.data;
    const sync = async () => {
      try {
        const open = await followUpApi.open();
        await reconcileNotifications(p, open.map((f) => f.reminderAt));
      } catch {
        // Reminder sync is best-effort; it retries on the next foreground.
      }
    };
    void sync();
    const sub = AppState.addEventListener('change', (s) => {
      if (s === 'active') {
        void sync();
      }
    });
    return () => sub.remove();
  }, [enabled, prefs.data]);
}
