import * as LocalAuthentication from 'expo-local-authentication';
import { useCallback, useEffect, useState } from 'react';
import { View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { signOut } from '../auth/actions';
import { useLock } from '../stores/lock';
import { spacing, usePalette } from '../theme';
import { Body, Button, Notice, Title } from './ui';

/**
 * Full-screen gate shown on cold start with a stored session and after the app spent longer than
 * the grace period in the background. Device passcode fallback is allowed.
 */
export function LockScreen() {
  const { t } = useTranslation();
  const p = usePalette();
  const unlock = useLock((s) => s.unlock);
  const [available, setAvailable] = useState<boolean | null>(null);
  const [failed, setFailed] = useState(false);

  const authenticate = useCallback(async () => {
    setFailed(false);
    const result = await LocalAuthentication.authenticateAsync({ promptMessage: t('lock.prompt'), disableDeviceFallback: false });
    if (result.success) {
      unlock();
    } else {
      setFailed(true);
    }
  }, [t, unlock]);

  useEffect(() => {
    let active = true;
    (async () => {
      const hasHardware = await LocalAuthentication.hasHardwareAsync();
      const enrolled = hasHardware && (await LocalAuthentication.isEnrolledAsync());
      const level = await LocalAuthentication.getEnrolledLevelAsync();
      const ok = enrolled || level !== LocalAuthentication.SecurityLevel.NONE;
      if (!active) {
        return;
      }
      setAvailable(ok);
      if (ok) {
        void authenticate();
      }
    })();
    return () => {
      active = false;
    };
  }, [authenticate]);

  return (
    <View style={{ flex: 1, backgroundColor: p.background, justifyContent: 'center', padding: spacing.xl, gap: spacing.lg }}>
      <Title>{t('lock.title')}</Title>
      <Body muted>{t('lock.subtitle')}</Body>
      {available === false ? (
        <>
          <Notice tone="warning">{t('lock.unavailable')}</Notice>
          <Button label={t('lock.continueWithout')} onPress={unlock} testID="lock-continue" />
        </>
      ) : (
        <Button label={t('lock.unlock')} onPress={authenticate} testID="lock-unlock" />
      )}
      {failed ? <Body style={{ color: p.danger }}>{t('lock.failed')}</Body> : null}
      <Button label={t('lock.signOut')} variant="ghost" onPress={() => void signOut()} />
    </View>
  );
}
