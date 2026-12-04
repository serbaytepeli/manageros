import { zodResolver } from '@hookform/resolvers/zod';
import { Link } from 'expo-router';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { KeyboardAvoidingView, Platform } from 'react-native';
import { useTranslation } from 'react-i18next';
import { z } from 'zod';

import { register } from '../../auth/actions';
import { FormField } from '../../components/form';
import { Body, Button, InlineError, Screen, Title } from '../../components/ui';
import { registerSchema } from '../../utils/validation';

type Values = z.infer<typeof registerSchema>;

export default function RegisterScreen() {
  const { t } = useTranslation();
  const [error, setError] = useState<unknown>(null);
  const { control, handleSubmit, formState } = useForm<Values>({
    resolver: zodResolver(registerSchema),
    defaultValues: { displayName: '', email: '', password: '' },
  });

  const onSubmit = handleSubmit(async (v) => {
    setError(null);
    try {
      await register(v.email, v.password, v.displayName);
    } catch (e) {
      setError(e);
    }
  });

  return (
    <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
      <Screen>
        <Title>{t('auth.register')}</Title>
        <FormField control={control} name="displayName" label={t('auth.displayName')} autoComplete="name" testID="register-name" />
        <FormField control={control} name="email" label={t('auth.email')} autoCapitalize="none" keyboardType="email-address" autoComplete="email" testID="register-email" />
        <FormField control={control} name="password" label={t('auth.password')} hint={t('auth.passwordHint')} secureTextEntry autoComplete="new-password" textContentType="newPassword" testID="register-password" />
        <InlineError error={error} />
        <Button label={t('auth.register')} onPress={onSubmit} loading={formState.isSubmitting} testID="register-submit" />
        <Link href="/login" style={{ textAlign: 'center', padding: 12 }}>
          <Body>{t('auth.toLogin')}</Body>
        </Link>
      </Screen>
    </KeyboardAvoidingView>
  );
}
