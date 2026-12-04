import Constants from 'expo-constants';

/**
 * Resolves the core API base URL.
 *
 * Order of precedence:
 *  1. EXPO_PUBLIC_API_URL (inlined at bundle time, e.g. http://192.168.1.20:8080)
 *  2. app.json -> expo.extra.apiUrl
 *  3. http://localhost:8080 (only correct for the iOS Simulator on the same Mac)
 *
 * A physical iPhone cannot reach the Mac through "localhost": set EXPO_PUBLIC_API_URL to the
 * Mac's LAN address. See docs/mobile-setup.md.
 */
export function resolveApiBaseUrl(
  envValue: string | undefined = process.env.EXPO_PUBLIC_API_URL,
  extraValue: unknown = Constants.expoConfig?.extra?.apiUrl,
): string {
  const candidate =
    (envValue && envValue.trim()) ||
    (typeof extraValue === 'string' && extraValue.trim()) ||
    'http://localhost:8080';
  return candidate.replace(/\/+$/, '');
}

export const API_BASE_URL = resolveApiBaseUrl();

/** True when the configured URL points at the device itself, which never works on a physical phone. */
export function isLoopbackUrl(url: string): boolean {
  return /^https?:\/\/(localhost|127\.0\.0\.1|\[::1\])(:\d+)?/i.test(url);
}
