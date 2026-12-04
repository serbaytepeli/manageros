import { randomUUID } from 'expo-crypto';
import * as Device from 'expo-device';

import { API_BASE_URL } from '../config/env';
import i18n from '../i18n';
import { clearRefreshToken, loadRefreshToken, saveRefreshToken } from '../auth/tokenStorage';
import { useSession } from '../stores/session';
import { createHttpClient } from './http';
import type { TokenResponse } from './types';

export function newIdempotencyKey(): string {
  return randomUUID();
}

export function deviceName(): string {
  return (Device.deviceName || Device.modelName || 'Mobile').slice(0, 100);
}

async function refreshAccessToken(): Promise<string | null> {
  const refreshToken = await loadRefreshToken();
  if (!refreshToken) {
    return null;
  }
  try {
    const tokens = await http.request<TokenResponse>('/api/v1/auth/refresh', {
      method: 'POST',
      body: { refreshToken },
      anonymous: true,
    });
    await applyTokens(tokens);
    return tokens.accessToken;
  } catch (e) {
    // A rejected or reused refresh token ends the session; network failures keep it for a retry.
    if (e instanceof Error && 'status' in e && (e as { status: number }).status !== 0) {
      await clearRefreshToken();
    }
    return null;
  }
}

export async function applyTokens(tokens: TokenResponse): Promise<void> {
  await saveRefreshToken(tokens.refreshToken);
  useSession.getState().setSignedIn(tokens.accessToken, tokens.user);
}

export const http = createHttpClient({
  baseUrl: () => API_BASE_URL,
  getAccessToken: () => useSession.getState().accessToken,
  refreshAccessToken,
  onSessionExpired: () => {
    void clearRefreshToken();
    useSession.getState().setSignedOut();
  },
  language: () => (i18n.language === 'en' ? 'en' : 'tr'),
});

/** Restores a session from the Keychain on cold start. */
export async function bootstrapSession(): Promise<void> {
  const token = await refreshAccessToken();
  if (!token) {
    useSession.getState().setSignedOut();
  }
}
