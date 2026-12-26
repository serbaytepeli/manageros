import * as SecureStore from 'expo-secure-store';
import { Linking } from 'react-native';

/** ChatGPT usage settings (from OpenAI's Sign in with ChatGPT guidelines: "Manage usage"). */
export const CHATGPT_USAGE_URL = 'https://chatgpt.com/settings/usage';

export function openChatGptUsage(): void {
  void Linking.openURL(CHATGPT_USAGE_URL);
}

const SECURE_OPTS: SecureStore.SecureStoreOptions = { keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY };
const welcomeKey = (userId: string) => `manageros.chatgptWelcome.${userId.replace(/[^A-Za-z0-9_.-]/g, '')}`;

/** The "You're using your ChatGPT plan" notice is shown once per ManagerOS account on this device. */
export async function welcomeShown(userId: string): Promise<boolean> {
  try {
    return (await SecureStore.getItemAsync(welcomeKey(userId), SECURE_OPTS)) === '1';
  } catch {
    return false;
  }
}

export async function markWelcomeShown(userId: string): Promise<void> {
  try {
    await SecureStore.setItemAsync(welcomeKey(userId), '1', SECURE_OPTS);
  } catch {
    // Not critical: the notice may be shown again.
  }
}
