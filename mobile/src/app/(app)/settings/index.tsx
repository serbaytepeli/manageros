import { useMutation, useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Alert } from 'react-native';
import { useTranslation } from 'react-i18next';

import { aiApi, authApi, preferencesApi } from '../../../api/endpoints';
import { keys, queryClient, useAiStatus, usePreferences } from '../../../api/queries';
import type { PreferencesResponse } from '../../../api/types';
import { signOut } from '../../../auth/actions';
import { Body, Button, Card, Choice, ErrorView, Field, InlineError, Loading, Notice, Row, Screen, SectionTitle, Toggle } from '../../../components/ui';
import { API_BASE_URL } from '../../../config/env';
import { ChatGptCard } from '../../../settings/ChatGptCard';
import { setLanguage } from '../../../i18n';
import { useSession } from '../../../stores/session';
import { useSettings } from '../../../stores/settings';
import { formatDate } from '../../../utils/date';

const THEMES = ['SYSTEM', 'LIGHT', 'DARK'] as const;
const LANGS = ['tr', 'en'] as const;
/** Offered default reminder times; a time set elsewhere (e.g. via the API) is shown as an extra option. */
const REMINDER_TIMES = ['08:00', '09:00', '10:00', '12:00', '14:00', '18:00'];

export default function SettingsScreen() {
  const { t, i18n } = useTranslation();
  const user = useSession((s) => s.user);
  const setTheme = useSettings((s) => s.setTheme);
  const prefs = usePreferences();
  const ai = useAiStatus();
  const usage = useQuery({ queryKey: keys.usage, queryFn: () => aiApi.usage(30) });
  const sessions = useQuery({ queryKey: keys.sessions, queryFn: authApi.sessions });
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');

  const update = useMutation({
    mutationFn: (patch: Partial<PreferencesResponse>) => {
      const { externalAiConsentAt: _ignored, ...base } = prefs.data!;
      return preferencesApi.update({ ...base, ...patch });
    },
    onSuccess: (p) => {
      queryClient.setQueryData(keys.preferences, p);
      setLanguage(p.language);
      setTheme(p.theme);
      void queryClient.invalidateQueries({ queryKey: keys.aiStatus });
    },
  });
  const consent = useMutation({
    mutationFn: (granted: boolean) => preferencesApi.setExternalAiConsent(granted),
    onSuccess: (p) => {
      queryClient.setQueryData(keys.preferences, p);
      void queryClient.invalidateQueries({ queryKey: keys.aiStatus });
    },
  });
  const revoke = useMutation({
    mutationFn: (id: string) => authApi.revokeSession(id),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.sessions }),
  });
  const changePassword = useMutation({
    mutationFn: () => authApi.changePassword(currentPassword, newPassword),
    onSuccess: () => {
      setCurrentPassword('');
      setNewPassword('');
      Alert.alert(t('common.saved'));
    },
  });

  if (prefs.isPending) {
    return <Loading />;
  }
  if (prefs.isError) {
    return <ErrorView error={prefs.error} onRetry={() => void prefs.refetch()} />;
  }
  const p = prefs.data;
  const status = ai.data;
  const reminderTime = (p.defaultReminderTime ?? '09:00').slice(0, 5);

  return (
    <Screen>
      <SectionTitle>{t('settings.profile')}</SectionTitle>
      <Card>
        <Body>{user?.displayName}</Body>
        <Body muted>{user?.email}</Body>
        <Body muted>{`${t('settings.apiUrl')}: ${API_BASE_URL}`}</Body>
      </Card>

      <Choice label={t('settings.language')} options={LANGS} value={p.language} onChange={(v) => v && update.mutate({ language: v })} labelFor={(l) => (l === 'tr' ? 'Türkçe' : 'English')} />
      <Choice label={t('settings.theme')} options={THEMES} value={p.theme} onChange={(v) => v && update.mutate({ theme: v })} labelFor={(x) => t(`settings.themes.${x}`)} />

      <SectionTitle>{t('settings.notifications')}</SectionTitle>
      <Card>
        <Toggle label={t('settings.briefing')} value={p.briefingEnabled} onChange={(v) => update.mutate({ briefingEnabled: v })} />
        <Toggle label={t('settings.weeklyReminder')} value={p.weeklyReminderEnabled} onChange={(v) => update.mutate({ weeklyReminderEnabled: v })} />
        <Choice label={t('settings.defaultReminderTime')} testID="settings-default-reminder-time"
          options={REMINDER_TIMES.includes(reminderTime) ? REMINDER_TIMES : [...REMINDER_TIMES, reminderTime].sort()} value={reminderTime}
          onChange={(v) => v && v !== reminderTime && update.mutate({ defaultReminderTime: v })} labelFor={(x) => x} />
        <Body muted>{t('settings.defaultReminderTimeHint')}</Body>
        <Body muted>{t('settings.notificationPrivacy')}</Body>
      </Card>

      <SectionTitle>{t('settings.ai')}</SectionTitle>
      <Card>
        <Toggle label={t('settings.aiEnabled')} value={p.aiEnabled} onChange={(v) => update.mutate({ aiEnabled: v })} testID="ai-enabled" />
        {status ? (
          <>
            <Row><Body muted style={{ flex: 1 }}>{t('settings.provider')}</Body><Body>{status.provider}</Body></Row>
            {status.model ? <Row><Body muted style={{ flex: 1 }}>{t('settings.model')}</Body><Body>{status.model}</Body></Row> : null}
            <Row><Body muted style={{ flex: 1 }}>{t('settings.destination')}</Body><Body>{status.processingDestination}</Body></Row>
            {status.simulated ? <Notice>{t('settings.simulatedProvider')}</Notice> : null}
            {status.external ? (
              <>
                <Notice tone="warning">{t('settings.externalConsentText')}</Notice>
                <Toggle label={t('settings.externalConsent')} value={status.consentGranted} onChange={(v) => consent.mutate(v)} testID="ai-consent" />
              </>
            ) : null}
            {status.provider === 'chatgpt_subscription' ? <ChatGptCard /> : null}
          </>
        ) : null}
        {usage.data ? (
          <>
            <Body style={{ fontWeight: '600' }}>{t('settings.usage')}</Body>
            <Body muted>{t('settings.requests', { count: usage.data.totalRequests })}</Body>
            <Body muted>{t('settings.tokens', { input: usage.data.inputTokens, output: usage.data.outputTokens })}</Body>
            {usage.data.estimatedCostUsd != null ? <Body muted>{t('settings.cost', { value: Number(usage.data.estimatedCostUsd).toFixed(4) })}</Body> : null}
          </>
        ) : null}
      </Card>
      <InlineError error={update.error ?? consent.error} />

      <SectionTitle>{t('settings.appLock')}</SectionTitle>
      <Body muted>{t('settings.appLockInfo')}</Body>

      <SectionTitle>{t('settings.sessions')}</SectionTitle>
      {sessions.data?.map((s) => (
        <Card key={s.id}>
          <Row>
            <Body style={{ flex: 1 }}>{s.deviceName ?? '—'}</Body>
            {s.current ? <Body muted>{t('settings.currentSession')}</Body> : (
              <Button compact variant="ghost" label={t('settings.revoke')} onPress={() => revoke.mutate(s.id)} />
            )}
          </Row>
          <Body muted>{formatDate(s.lastUsedAt ?? s.createdAt, i18n.language)}</Body>
        </Card>
      ))}

      <SectionTitle>{t('settings.changePassword')}</SectionTitle>
      <Field label={t('settings.currentPassword')} value={currentPassword} onChangeText={setCurrentPassword} secureTextEntry />
      <Field label={t('settings.newPassword')} value={newPassword} onChangeText={setNewPassword} secureTextEntry hint={t('auth.passwordHint')} />
      <InlineError error={changePassword.error} />
      <Button variant="secondary" label={t('settings.changePassword')} disabled={!currentPassword || newPassword.length < 10}
        loading={changePassword.isPending} onPress={() => changePassword.mutate()} />

      <Button variant="secondary" label={t('settings.logout')} onPress={() => void signOut()} testID="logout" />
      <Button variant="danger" label={t('settings.logoutAll')} onPress={() => void signOut({ everywhere: true })} />
    </Screen>
  );
}
