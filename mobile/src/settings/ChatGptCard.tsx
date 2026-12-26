import { useMutation, useQuery } from '@tanstack/react-query';
import { useEffect, useRef } from 'react';
import { Alert, Linking, Share } from 'react-native';
import { useTranslation } from 'react-i18next';

import { chatGptApi } from '../api/endpoints';
import { keys, queryClient } from '../api/queries';
import type { ChatGptStatus } from '../api/types';
import { Body, Button, Card, Choice, InlineError, Notice, Row, SectionTitle } from '../components/ui';
import { useSession } from '../stores/session';
import { formatDateTime } from '../utils/date';
import { markWelcomeShown, openChatGptUsage, welcomeShown } from './chatgpt';

const FAILED = new Set(['DENIED', 'FAILED', 'EXPIRED']);

/**
 * Settings → AI → ChatGPT plan. Connection status, account, model and disconnect for the signed-in manager's
 * own connection. Sign-in itself completes in a browser on the Mac (127.0.0.1 loopback callback).
 */
export function ChatGptCard() {
  const { t, i18n } = useTranslation();
  const userId = useSession((s) => s.user?.id);
  const status = useQuery({
    queryKey: keys.chatGpt,
    queryFn: chatGptApi.status,
    // Poll while a browser sign-in is in progress so the card updates by itself.
    refetchInterval: (q) => (q.state.data?.pending ? 3000 : false),
  });
  const s = status.data;
  const connected = s?.status === 'CONNECTED';
  const models = useQuery({ queryKey: keys.chatGptModels, queryFn: chatGptApi.models, enabled: connected, retry: false });

  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: keys.chatGpt });
    void queryClient.invalidateQueries({ queryKey: keys.chatGptModels });
  };
  const connect = useMutation({ mutationFn: (newAccount: boolean) => chatGptApi.connect(newAccount), onSuccess: refresh });
  const selectModel = useMutation({
    mutationFn: (model: string) => chatGptApi.selectModel(model),
    onSuccess: (m) => {
      queryClient.setQueryData(keys.chatGptModels, m);
      refresh();
    },
  });
  const disconnect = useMutation({
    mutationFn: (forgetAccount: boolean) => chatGptApi.disconnect(forgetAccount),
    onSuccess: (r) => {
      queryClient.removeQueries({ queryKey: keys.chatGptModels });
      refresh();
      if (r.hadTokens && !r.revoked) {
        Alert.alert(t('chatgpt.title'), t('chatgpt.revokeUnconfirmed'), [
          { text: t('chatgpt.manageUsage'), onPress: openChatGptUsage },
          { text: t('chatgpt.gotIt'), style: 'cancel' },
        ]);
      }
    },
  });

  useWelcomeOnce(s, userId);

  if (!s) {
    return status.error ? <InlineError error={status.error} /> : null;
  }
  if (!s.providerActive) {
    return <Notice testID="chatgpt-provider-off">{t('chatgpt.providerOff')}</Notice>;
  }

  const confirmDisconnect = (forgetAccount: boolean) =>
    Alert.alert(t('chatgpt.title'), t('chatgpt.disconnectConfirm'), [
      { text: t('common.cancel'), style: 'cancel' },
      { text: forgetAccount ? t('chatgpt.otherAccount') : t('chatgpt.disconnect'), style: 'destructive', onPress: () => disconnect.mutate(forgetAccount) },
    ]);
  const attemptCode = s.lastAttempt && FAILED.has(s.lastAttempt.outcome) ? s.lastAttempt.code : null;

  return (
    <Card testID="chatgpt-card">
      <SectionTitle>{t('chatgpt.title')}</SectionTitle>

      {s.status === 'NOT_CONNECTED' ? <Body muted>{t('chatgpt.intro')}</Body> : null}
      {s.status === 'REAUTH_REQUIRED' ? <Notice tone="warning">{t('chatgpt.reauthNeeded')}</Notice> : null}
      {s.status === 'PLAN_USAGE_DISABLED' ? <Notice tone="warning">{t('chatgpt.planDisabled')}</Notice> : null}

      {connected ? (
        <>
          <Row>
            <Body style={{ flex: 1, fontWeight: '600' }} testID="chatgpt-using-plan">{t('chatgpt.usingPlan')}</Body>
            <Button compact variant="ghost" label={t('chatgpt.manageUsage')} onPress={openChatGptUsage} testID="chatgpt-manage-usage" />
          </Row>
          {s.email ? <Row><Body muted style={{ flex: 1 }}>{t('chatgpt.account')}</Body><Body testID="chatgpt-email">{s.email}</Body></Row> : null}
          {models.data && models.data.models.length > 0 ? (
            <Choice label={t('chatgpt.model')} testID="chatgpt-model" options={models.data.models.map((m) => m.slug)}
              value={models.data.selected ?? s.model ?? undefined}
              labelFor={(slug) => models.data.models.find((m) => m.slug === slug)?.displayName ?? slug}
              onChange={(v) => v && v !== models.data.selected && selectModel.mutate(v)} />
          ) : s.model ? (
            <Row><Body muted style={{ flex: 1 }}>{t('chatgpt.model')}</Body><Body>{s.model}</Body></Row>
          ) : null}
          {models.error ? <InlineError error={models.error} /> : null}
        </>
      ) : null}

      {s.lastErrorCode ? (
        <Notice tone="danger" testID="chatgpt-last-error">{t(`errors.${s.lastErrorCode}`, { defaultValue: t('errors.unknown') })}</Notice>
      ) : null}
      {s.lastErrorCode === 'chatgpt-usage-limit' && !connected ? (
        <Button label={t('chatgpt.manageUsage')} onPress={openChatGptUsage} />
      ) : null}
      {attemptCode && !s.pending ? <Notice tone="warning" testID="chatgpt-attempt-error">{t(`errors.${attemptCode}`, { defaultValue: t('errors.unknown') })}</Notice> : null}

      {s.pending ? (
        <>
          <Body muted>{t('chatgpt.openOnMac')}</Body>
          <Body selectable testID="chatgpt-connect-url">{s.pending.connectUrl}</Body>
          <Body muted>{t('chatgpt.expires', { time: formatDateTime(s.pending.expiresAt, i18n.language) })}</Body>
          <Button variant="secondary" label={t('chatgpt.share')} onPress={() => void Share.share({ message: s.pending!.connectUrl })} />
          <Button variant="ghost" label={t('chatgpt.openHere')} onPress={() => void Linking.openURL(s.pending!.connectUrl)} />
          <Body muted testID="chatgpt-waiting">{t('chatgpt.waiting')}</Body>
        </>
      ) : null}

      {!connected && !s.pending ? (
        <Button testID="chatgpt-connect" loading={connect.isPending}
          label={s.status === 'REAUTH_REQUIRED' ? t('chatgpt.reconnect') : s.status === 'PLAN_USAGE_DISABLED' ? t('chatgpt.allowPlan') : t('chatgpt.continue')}
          onPress={() => connect.mutate(false)} />
      ) : null}

      {s.status !== 'NOT_CONNECTED' ? (
        <>
          <Button variant="danger" label={t('chatgpt.disconnect')} loading={disconnect.isPending && disconnect.variables === false}
            onPress={() => confirmDisconnect(false)} testID="chatgpt-disconnect" />
          <Button variant="ghost" label={t('chatgpt.otherAccount')} onPress={() => confirmDisconnect(true)} testID="chatgpt-other-account" />
        </>
      ) : null}
      <InlineError error={connect.error ?? selectModel.error ?? disconnect.error} />
    </Card>
  );
}

/** One-time "You're using your ChatGPT plan" confirmation after the first successful connection. */
function useWelcomeOnce(s: ChatGptStatus | undefined, userId: string | undefined) {
  const { t } = useTranslation();
  const checked = useRef(false);
  useEffect(() => {
    if (!userId || s?.status !== 'CONNECTED' || checked.current) {
      return;
    }
    checked.current = true;
    void welcomeShown(userId).then((shown) => {
      if (!shown) {
        void markWelcomeShown(userId);
        Alert.alert(t('chatgpt.welcomeTitle'), t('chatgpt.welcomeBody'), [{ text: t('chatgpt.gotIt') }]);
      }
    });
  }, [s?.status, userId, t]);
}

/** "Using ChatGPT plan · Manage usage" near AI composers (Smart Capture, Communication Coach). */
export function ChatGptPlanBadge({ active }: { active: boolean }) {
  const { t } = useTranslation();
  if (!active) {
    return null;
  }
  return (
    <Row>
      <Body muted style={{ flex: 1 }} testID="chatgpt-plan-badge">{t('chatgpt.usingPlan')}</Body>
      <Button compact variant="ghost" label={t('chatgpt.manageUsage')} onPress={openChatGptUsage} />
    </Row>
  );
}
