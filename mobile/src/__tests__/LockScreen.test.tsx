import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import * as LocalAuthentication from 'expo-local-authentication';

import '../i18n';
import { LockScreen } from '../components/LockScreen';
import { useLock } from '../stores/lock';

jest.mock('expo-local-authentication', () => ({
  hasHardwareAsync: jest.fn(),
  isEnrolledAsync: jest.fn(),
  getEnrolledLevelAsync: jest.fn(),
  authenticateAsync: jest.fn(),
  SecurityLevel: { NONE: 0, SECRET: 1, BIOMETRIC_WEAK: 2, BIOMETRIC_STRONG: 3 },
}));
jest.mock('../auth/actions', () => ({ signOut: jest.fn() }));

const LA = LocalAuthentication as jest.Mocked<typeof LocalAuthentication>;

describe('LockScreen', () => {
  beforeEach(() => {
    useLock.setState({ locked: true, backgroundedAt: null });
    jest.clearAllMocks();
  });

  it('unlocks after successful biometric authentication', async () => {
    LA.hasHardwareAsync.mockResolvedValue(true);
    LA.isEnrolledAsync.mockResolvedValue(true);
    LA.getEnrolledLevelAsync.mockResolvedValue(3 as never);
    LA.authenticateAsync.mockResolvedValue({ success: true } as never);
    await render(<LockScreen />);
    await waitFor(() => expect(useLock.getState().locked).toBe(false));
  });

  it('stays locked and reports failure', async () => {
    LA.hasHardwareAsync.mockResolvedValue(true);
    LA.isEnrolledAsync.mockResolvedValue(true);
    LA.getEnrolledLevelAsync.mockResolvedValue(3 as never);
    LA.authenticateAsync.mockResolvedValue({ success: false, error: 'user_cancel' } as never);
    await render(<LockScreen />);
    expect(await screen.findByText('Doğrulama başarısız oldu.')).toBeTruthy();
    expect(useLock.getState().locked).toBe(true);
  });

  it('explains and allows continuing when the device has no lock configured', async () => {
    LA.hasHardwareAsync.mockResolvedValue(false);
    LA.isEnrolledAsync.mockResolvedValue(false);
    LA.getEnrolledLevelAsync.mockResolvedValue(0 as never);
    await render(<LockScreen />);
    await fireEvent.press(await screen.findByTestId('lock-continue'));
    expect(LA.authenticateAsync).not.toHaveBeenCalled();
    expect(useLock.getState().locked).toBe(false);
  });
});
