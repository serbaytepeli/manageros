import { applyTokens, deviceName } from '../api/client';
import { authApi } from '../api/endpoints';
import { queryClient } from '../api/queries';
import { clearAllDrafts } from '../drafts/draftStore';
import { detectLanguage } from '../i18n';
import { cancelAllNotifications } from '../notifications/reconcile';
import { useLock } from '../stores/lock';
import { useSession } from '../stores/session';
import { clearRefreshToken } from './tokenStorage';

export async function signIn(email: string, password: string): Promise<void> {
  const tokens = await authApi.login({ email: email.trim(), password, deviceName: deviceName() });
  useLock.getState().unlock();
  await applyTokens(tokens);
}

export async function register(email: string, password: string, displayName: string): Promise<void> {
  const tokens = await authApi.register({
    email: email.trim(),
    password,
    displayName: displayName.trim(),
    language: detectLanguage(),
    timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone || 'Europe/Istanbul',
    deviceName: deviceName(),
  });
  useLock.getState().unlock();
  await applyTokens(tokens);
}

/** Ends the session locally even if the server call fails, and wipes on-device data. */
export async function signOut(options: { everywhere?: boolean } = {}): Promise<void> {
  try {
    await (options.everywhere ? authApi.logoutAll() : authApi.logout());
  } catch {
    // The local session is cleared regardless.
  }
  await wipeLocalData();
}

export async function wipeLocalData(): Promise<void> {
  await clearRefreshToken();
  await Promise.allSettled([clearAllDrafts(), cancelAllNotifications()]);
  queryClient.clear();
  useSession.getState().setSignedOut();
}
