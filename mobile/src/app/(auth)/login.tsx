import { zodResolver } from '@hookform/resolvers/zod';
import { Link } from 'expo-router';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { KeyboardAvoidingView, Platform } from 'react-native';
import { useTranslation } from 'react-i18next';
import { z } from 'zod';

import { signIn } from '../../auth/actions';
import { FormField } from '../../components/form';
import { Body, Button, InlineError, Notice, Screen, Title } from '../../components/ui';
import { API_BASE_URL, isLoopbackUrl } from '../../config/env';
import { loginSchema } from '../../utils/validation';

type Values = z.infer<typeof loginSchema>;

export default function LoginScreen() {
  const { t } = useTranslation();
  const [error, setError] = useState<unknown>(null);
  const { control, handleSubmit, formState } = useForm<Values>({
    resolver: zodResolver(loginSchema),
    defaultValues: { email: '', password: '' },
  });

  const onSubmit = handleSubmit(async (v) => {
    setError(null);
    try {
      await signIn(v.email, v.password);
    } catch (e) {
      setError(e);
    }
  });

  return (
    <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
      <Screen>
        <Title>{t('auth.welcome')}</Title>
        <Body muted>{t('auth.tagline')}</Body>
        <FormField control={control} name="email" label={t('auth.email')} autoCapitalize="none" keyboardType="email-address" autoComplete="email" textContentType="username" testID="login-email" />
        <FormField control={control} name="password" label={t('auth.password')} secureTextEntry autoComplete="current-password" textContentType="password" testID="login-password" />
        <InlineError error={error} />
        <Button label={t('auth.login')} onPress={onSubmit} loading={formState.isSubmitting} testID="login-submit" />
        <Link href="/register" style={{ textAlign: 'center', padding: 12 }}>
          <Body>{t('auth.toRegister')}</Body>
        </Link>
        <Body muted>{t('auth.apiUrl', { url: API_BASE_URL })}</Body>
        {isLoopbackUrl(API_BASE_URL) && Platform.OS !== 'web' ? <Notice tone="warning">{t('auth.loopbackWarning')}</Notice> : null}
      </Screen>
    </KeyboardAvoidingView>
  );
}
