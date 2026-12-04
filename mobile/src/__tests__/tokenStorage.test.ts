import * as SecureStore from 'expo-secure-store';

import { clearRefreshToken, loadRefreshToken, saveRefreshToken } from '../auth/tokenStorage';

describe('refresh token storage', () => {
  it('stores the token only in SecureStore with device-only accessibility', async () => {
    await saveRefreshToken('rt-123');
    expect(SecureStore.setItemAsync).toHaveBeenCalledWith('manageros.refreshToken', 'rt-123', { keychainAccessible: 'WHEN_UNLOCKED_THIS_DEVICE_ONLY' });
    await expect(loadRefreshToken()).resolves.toBe('rt-123');
    await clearRefreshToken();
    await expect(loadRefreshToken()).resolves.toBeNull();
  });
});
