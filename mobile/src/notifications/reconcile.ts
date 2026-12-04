import * as Notifications from 'expo-notifications';

import i18n from '../i18n';
import { planReminders, ReminderPrefs } from './plan';

Notifications.setNotificationHandler({
  handleNotification: async () => ({
    shouldShowBanner: true,
    shouldShowList: true,
    shouldPlaySound: false,
    shouldSetBadge: false,
  }),
});

export async function ensurePermission(): Promise<boolean> {
  const current = await Notifications.getPermissionsAsync();
  if (current.granted) {
    return true;
  }
  if (!current.canAskAgain) {
    return false;
  }
  const asked = await Notifications.requestPermissionsAsync();
  return asked.granted;
}

/**
 * Replaces all scheduled local notifications with the current plan. Idempotent; called after
 * preferences or follow-ups change and when the app comes to the foreground.
 */
export async function reconcileNotifications(prefs: ReminderPrefs, followUpReminders: (string | null)[]): Promise<number> {
  const granted = await ensurePermission();
  await Notifications.cancelAllScheduledNotificationsAsync();
  if (!granted) {
    return 0;
  }
  const plan = planReminders(prefs, followUpReminders, new Date());
  const title = i18n.t('notifications.genericTitle');
  for (const item of plan) {
    if (item.kind === 'followUp') {
      await Notifications.scheduleNotificationAsync({
        content: { title, body: i18n.t('notifications.followUpBody') },
        trigger: { type: Notifications.SchedulableTriggerInputTypes.DATE, date: item.date },
      });
    } else {
      await Notifications.scheduleNotificationAsync({
        content: { title, body: i18n.t(item.kind === 'weekly' ? 'notifications.weeklyBody' : 'notifications.genericBody') },
        trigger: { type: Notifications.SchedulableTriggerInputTypes.WEEKLY, weekday: item.weekday, hour: item.hour, minute: item.minute },
      });
    }
  }
  return plan.length;
}

export async function cancelAllNotifications(): Promise<void> {
  await Notifications.cancelAllScheduledNotificationsAsync();
}
