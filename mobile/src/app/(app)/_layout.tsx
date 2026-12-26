import { Stack } from 'expo-router';
import { useEffect } from 'react';
import { AppState } from 'react-native';
import { useTranslation } from 'react-i18next';

import { LockScreen } from '../../components/LockScreen';
import { useReminderSync } from '../../notifications/useReminderSync';
import { shouldRelock, useLock } from '../../stores/lock';
import { usePreferenceSync } from '../../stores/usePreferenceSync';
import { usePalette } from '../../theme';

export const unstable_settings = { initialRouteName: '(tabs)' };

export default function AppLayout() {
  const { t } = useTranslation();
  const p = usePalette();
  const locked = useLock((s) => s.locked);

  useReminderSync(!locked);
  usePreferenceSync(!locked);

  useEffect(() => {
    const sub = AppState.addEventListener('change', (state) => {
      const lock = useLock.getState();
      if (state === 'background') {
        lock.markBackgrounded(Date.now());
      } else if (state === 'active' && shouldRelock(lock.backgroundedAt, Date.now())) {
        lock.lock();
      }
    });
    return () => sub.remove();
  }, []);

  if (locked) {
    return <LockScreen />;
  }

  return (
    <Stack
      screenOptions={{
        headerStyle: { backgroundColor: p.surface },
        headerTintColor: p.text,
        contentStyle: { backgroundColor: p.background },
        headerBackTitle: t('common.back'),
      }}
    >
      <Stack.Screen name="(tabs)" options={{ headerShown: false }} />
      <Stack.Screen name="member/[id]" options={{ title: t('team.title') }} />
      <Stack.Screen name="member/edit" options={{ title: t('team.edit'), presentation: 'modal' }} />
      <Stack.Screen name="member/assign" options={{ title: t('team.assignTask') }} />
      <Stack.Screen name="observations/index" options={{ title: t('observations.title') }} />
      <Stack.Screen name="observations/edit" options={{ title: t('observations.add'), presentation: 'modal' }} />
      <Stack.Screen name="follow-up/[id]" options={{ title: t('followUps.title') }} />
      <Stack.Screen name="follow-up/edit" options={{ title: t('followUps.add'), presentation: 'modal' }} />
      <Stack.Screen name="agenda/index" options={{ title: t('agenda.title') }} />
      <Stack.Screen name="agenda/edit" options={{ title: t('agenda.add'), presentation: 'modal' }} />
      <Stack.Screen name="achievements/index" options={{ title: t('achievements.title') }} />
      <Stack.Screen name="achievements/edit" options={{ title: t('achievements.add'), presentation: 'modal' }} />
      <Stack.Screen name="strategy/index" options={{ title: t('strategy.title') }} />
      <Stack.Screen name="strategy/edit" options={{ title: t('strategy.add'), presentation: 'modal' }} />
      <Stack.Screen name="reports/index" options={{ title: t('reports.title') }} />
      <Stack.Screen name="reports/new" options={{ title: t('reports.generate'), presentation: 'modal' }} />
      <Stack.Screen name="reports/[id]" options={{ title: t('reports.title') }} />
      <Stack.Screen name="coach" options={{ title: t('coach.title') }} />
      <Stack.Screen name="settings/index" options={{ title: t('settings.title') }} />
      <Stack.Screen name="settings/privacy" options={{ title: t('privacy.title') }} />
    </Stack>
  );
}
