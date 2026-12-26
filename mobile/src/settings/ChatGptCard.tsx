import { useMutation, useQuery } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Alert, AppState, Linking, Share } from 'react-native';
import { useTranslation } from 'react-i18next';

import { chatGptApi } from '../api/endpoints';
import { keys, queryClient, useAiStatus, useChatGptStatus } from '../api/queries';
import type { ChatGptStatus } from '../api/types';
import { Body, Button, Card, Choice, InlineError, Notice, Row, SectionTitle } from '../components/ui';
import { useSession } from '../stores/session';
import { formatDateTime } from '../utils/date';
import { markWelcomeShown, openChatGptUsage, welcomeShown } from './chatgpt';

/** Attempt outcomes shown as a warning under the card (status-specific outcomes have their own notice). */
const FAILED = new Set(['DENIED', 'FAILED', 'EXPIRED']);
/** How often the card asks the server while a sign-in is in progress. */
export const CHATGPT_POLL_MS = 2000;

/** Refetch the connection status whenever the app returns to the foreground (e.g. from the browser). */
function useRefetchOnForeground() {
  useEffect(() => {
    const sub = AppState.addEventListener('change', (state) => {
      if (state === 'active') {
        void queryClient.invalidateQueries({ queryKey: keys.chatGpt });
      }
    });
    return () => sub.remove();
  }, []);
}

/**
 * Settings → AI → ChatGPT plan. Connection status, account, model and disconnect for the signed-in manager's
 * own connection. Sign-in itself completes in a browser on the Mac (127.0.0.1 loopback callback); the card keeps
 * polling until the server reports the attempt finished, then shows the result by itself.
 */
export function ChatGptCard() {
  const { t, i18n } = useTranslation();
  const userId = useSession((s) => s.user?.id);
  const [justConnected, setJustConnected] = useState(false);
  const status = useQuery({
    queryKey: keys.chatGpt,
    queryFn: chatGptApi.status,
    // Poll while the sign-in waits for the browser *and* while its tokens are being validated (inProgress);
    // a failed poll does not stop it, the next one tries again.
    refetchInterval: (q) => (q.state.data?.inProgress ? CHATGPT_POLL_MS : false),
  });
  const s = status.data;
  const connected = s?.status === 'CONNECTED';
  const models = useQuery({ queryKey: keys.chatGptModels, queryFn: chatGptApi.models, enabled: connected, retry: false });
  useRefetchOnForeground();

  // Announce the outcome once an attempt that this screen watched has finished (state adjusted while rendering,
  // as React recommends for values derived from a change; the model list loads by itself once connected).
  const [watchedInProgress, setWatchedInProgress] = useState(false);
  if (s && s.inProgress !== watchedInProgress) {
    setWatchedInProgress(s.inProgress);
    setJustConnected(!s.inProgress && s.lastAttempt?.outcome === 'CONNECTED' && s.status === 'CONNECTED');
  }

  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: keys.chatGpt });
    void queryClient.invalidateQueries({ queryKey: keys.chatGptModels });
  };
  const connect = useMutation({
    mutationFn: (newAccount: boolean) => chatGptApi.connect(newAccount),
    onSuccess: (start) => {
      // Show the link at once and start polling without waiting for the next status fetch.
      queryClient.setQueryData<ChatGptStatus>(keys.chatGpt, (old) => old && {
        ...old, inProgress: true, pending: { connectUrl: start.connectUrl, expiresAt: start.expiresAt },
        lastAttempt: { outcome: 'PENDING', code: null, at: new Date().toISOString() },
      });
      refresh();
    },
  });
  const recheck = useMutation({
    mutationFn: chatGptApi.recheck,
    onSuccess: (next) => {
      queryClient.setQueryData(keys.chatGpt, next);
      refresh();
    },
    onError: refresh,
  });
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
      setJustConnected(false);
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

  const confirmDisconnect = () =>
    Alert.alert(t('chatgpt.title'), t('chatgpt.disconnectConfirm'), [
      { text: t('common.cancel'), style: 'cancel' },
      { text: t('chatgpt.disconnect'), style: 'destructive', onPress: () => disconnect.mutate(false) },
    ]);
  // Switching accounts never removes the current connection up front: it stays in use until the new account's
  // sign-in has been validated on the server.
  const confirmOtherAccount = () =>
    Alert.alert(t('chatgpt.otherAccount'), t('chatgpt.otherAccountConfirm'), [
      { text: t('common.cancel'), style: 'cancel' },
      { text: t('chatgpt.continue'), onPress: () => connect.mutate(true) },
    ]);

  const signedIn = s.status !== 'NOT_CONNECTED';
  const completing = s.inProgress && !s.pending;
  const attemptCode = !s.inProgress && s.lastAttempt && FAILED.has(s.lastAttempt.outcome) ? s.lastAttempt.code : null;
  const switchFailed = !s.inProgress && s.lastAttempt?.outcome === 'SWITCH_FAILED' ? s.lastAttempt : null;
  const canStart = !s.inProgress && (s.status === 'NOT_CONNECTED' || s.status === 'REAUTH_REQUIRED' || s.status === 'PLAN_USAGE_DISABLED');
  const canRecheck = !s.inProgress && (s.status === 'NOT_ELIGIBLE' || s.status === 'UNVERIFIED');
  // NOT_ELIGIBLE already explains itself; for other states the last error adds the specific reason.
  const showLastError = s.lastErrorCode && s.status !== 'NOT_ELIGIBLE';

  return (
    <Card testID="chatgpt-card">
      <SectionTitle>{t('chatgpt.title')}</SectionTitle>

      {s.status === 'NOT_CONNECTED' && !s.inProgress ? <Body muted>{t('chatgpt.intro')}</Body> : null}
      {s.status === 'REAUTH_REQUIRED' ? <Notice tone="warning">{t('chatgpt.reauthNeeded')}</Notice> : null}
      {s.status === 'PLAN_USAGE_DISABLED' ? <Notice tone="warning">{t('chatgpt.planDisabled')}</Notice> : null}
      {s.status === 'NOT_ELIGIBLE' ? <Notice tone="danger" testID="chatgpt-not-eligible">{t('chatgpt.notEligible')}</Notice> : null}
      {s.status === 'UNVERIFIED' ? <Notice tone="warning" testID="chatgpt-unverified">{t('chatgpt.unverified')}</Notice> : null}
      {justConnected && connected ? <Notice tone="success" testID="chatgpt-connected-now">{t('chatgpt.connectedNow')}</Notice> : null}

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
      ) : signedIn && s.email ? (
        <Row><Body muted style={{ flex: 1 }}>{t('chatgpt.account')}</Body><Body testID="chatgpt-email">{s.email}</Body></Row>
      ) : null}

      {showLastError ? (
        <Notice tone="danger" testID="chatgpt-last-error">{t(`errors.${s.lastErrorCode}`, { defaultValue: t('errors.unknown') })}</Notice>
      ) : null}
      {s.lastErrorCode === 'chatgpt-usage-limit' && !connected ? (
        <Button label={t('chatgpt.manageUsage')} onPress={openChatGptUsage} />
      ) : null}
      {switchFailed ? (
        <Notice tone="warning" testID="chatgpt-switch-failed">
          {`${t('chatgpt.switchFailed')} ${t(`errors.${switchFailed.code ?? 'unknown'}`, { defaultValue: t('errors.unknown') })}`}
        </Notice>
      ) : null}
      {attemptCode ? <Notice tone="warning" testID="chatgpt-attempt-error">{t(`errors.${attemptCode}`, { defaultValue: t('errors.unknown') })}</Notice> : null}

      {s.pending ? (
        <>
          <Body muted>{t('chatgpt.openOnMac')}</Body>
          <Body selectable testID="chatgpt-connect-url">{s.pending.connectUrl}</Body>
          <Body muted>{t('chatgpt.expires', { time: formatDateTime(s.pending.expiresAt, i18n.language) })}</Body>
          <Button variant="secondary" label={t('chatgpt.share')} onPress={() => void Share.share({ message: s.pending!.connectUrl })} />
          <Button variant="ghost" label={t('chatgpt.openHere')} onPress={() => void Linking.openURL(s.pending!.connectUrl)} />
        </>
      ) : null}
      {s.inProgress ? (
        <Row>
          <ActivityIndicator />
          <Body muted style={{ flex: 1 }} testID={completing ? 'chatgpt-completing' : 'chatgpt-waiting'}>
            {completing ? t('chatgpt.completing') : t('chatgpt.waiting')}
          </Body>
        </Row>
      ) : null}

      {canStart ? (
        <Button testID="chatgpt-connect" loading={connect.isPending}
          label={s.status === 'REAUTH_REQUIRED' ? t('chatgpt.reconnect') : s.status === 'PLAN_USAGE_DISABLED' ? t('chatgpt.allowPlan') : t('chatgpt.continue')}
          onPress={() => connect.mutate(false)} />
      ) : null}
      {canRecheck ? (
        <Button testID="chatgpt-recheck" variant="secondary" loading={recheck.isPending} label={t('chatgpt.recheck')}
          onPress={() => recheck.mutate()} />
      ) : null}

      {signedIn ? (
        <>
          <Button variant="danger" label={t('chatgpt.disconnect')} loading={disconnect.isPending}
            onPress={confirmDisconnect} testID="chatgpt-disconnect" />
          {!s.inProgress ? (
            <Button variant="ghost" label={t('chatgpt.otherAccount')} onPress={confirmOtherAccount} testID="chatgpt-other-account" />
          ) : null}
        </>
      ) : null}
      <InlineError error={connect.error ?? recheck.error ?? selectModel.error ?? disconnect.error} />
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

/**
 * Near AI composers (Smart Capture, Communication Coach): "Using ChatGPT plan · Manage usage" only while this
 * manager's connection is actually usable; otherwise a short hint pointing to Settings.
 */
export function ChatGptPlanBadge() {
  const { t } = useTranslation();
  const usesPlan = useAiStatus().data?.provider === 'chatgpt_subscription';
  const status = useChatGptStatus(usesPlan);
  if (!usesPlan || !status.data) {
    return null;
  }
  if (status.data.status !== 'CONNECTED') {
    return <Body muted testID="chatgpt-plan-unavailable">{t('chatgpt.planUnavailable')}</Body>;
  }
  return (
    <Row>
      <Body muted style={{ flex: 1 }} testID="chatgpt-plan-badge">{t('chatgpt.usingPlan')}</Body>
      <Button compact variant="ghost" label={t('chatgpt.manageUsage')} onPress={openChatGptUsage} />
    </Row>
  );
}
