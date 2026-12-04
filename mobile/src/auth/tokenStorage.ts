import * as SecureStore from 'expo-secure-store';

/**
 * Refresh token lives only in the iOS Keychain / Android Keystore via SecureStore, bound to this
 * device and readable only while unlocked. The access token is kept in memory only.
 * There is deliberately no fallback to AsyncStorage or plain files.
 */
const REFRESH_KEY = 'manageros.refreshToken';
const OPTIONS: SecureStore.SecureStoreOptions = {
  keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY,
};

export async function saveRefreshToken(token: string): Promise<void> {
  await SecureStore.setItemAsync(REFRESH_KEY, token, OPTIONS);
}

export async function loadRefreshToken(): Promise<string | null> {
  return SecureStore.getItemAsync(REFRESH_KEY, OPTIONS);
}

export async function clearRefreshToken(): Promise<void> {
  await SecureStore.deleteItemAsync(REFRESH_KEY, OPTIONS);
}
