import { useMutation } from '@tanstack/react-query';
import { File, Paths } from 'expo-file-system';
import * as Sharing from 'expo-sharing';
import { useState } from 'react';
import { Alert } from 'react-native';
import { useTranslation } from 'react-i18next';

import { privacyApi } from '../../../api/endpoints';
import { invalidateRecords } from '../../../api/queries';
import { wipeLocalData } from '../../../auth/actions';
import { Body, Button, Card, Field, InlineError, Notice, Screen, SectionTitle } from '../../../components/ui';
import { clearAllDrafts } from '../../../drafts/draftStore';

export default function PrivacyScreen() {
  const { t } = useTranslation();
  const [password, setPassword] = useState('');
  const [confirmation, setConfirmation] = useState('');

  const exportData = useMutation({
    mutationFn: async () => {
      const data = await privacyApi.export();
      // Written to the cache directory only for the share sheet and removed right after.
      const file = new File(Paths.cache, `manageros-export-${Date.now()}.json`);
      file.create();
      file.write(JSON.stringify(data, null, 2));
      try {
        await Sharing.shareAsync(file.uri, { mimeType: 'application/json', UTI: 'public.json' });
      } finally {
        file.delete();
      }
    },
  });
  const erase = useMutation({
    mutationFn: () => privacyApi.eraseContent(password, confirmation),
    onSuccess: async () => {
      setPassword('');
      setConfirmation('');
      await clearAllDrafts();
      await invalidateRecords();
      Alert.alert(t('privacy.done'));
    },
  });
  const deleteAccount = useMutation({
    mutationFn: () => privacyApi.deleteAccount(password, confirmation),
    onSuccess: () => wipeLocalData(),
  });
  const ready = password.length > 0 && confirmation === 'DELETE';

  return (
    <Screen>
      <Notice>{t('privacy.principles')}</Notice>

      <SectionTitle>{t('privacy.export')}</SectionTitle>
      <Body muted>{t('privacy.exportHint')}</Body>
      <Button variant="secondary" label={t('privacy.export')} loading={exportData.isPending} onPress={() => exportData.mutate()} />
      <InlineError error={exportData.error} />

      <SectionTitle>{t('privacy.localData')}</SectionTitle>
      <Button variant="secondary" label={t('privacy.clearDrafts')} onPress={() => void clearAllDrafts().then(() => Alert.alert(t('privacy.draftsCleared')))} />

      <Card>
        <Body muted>{t('privacy.eraseHint')}</Body>
        <Body muted>{t('privacy.deleteHint')}</Body>
        <Field label={t('privacy.password')} value={password} onChangeText={setPassword} secureTextEntry />
        <Field label={t('privacy.typeDelete')} value={confirmation} onChangeText={setConfirmation} autoCapitalize="characters" testID="privacy-confirm" />
        <InlineError error={erase.error ?? deleteAccount.error} />
        <Button variant="danger" label={t('privacy.erase')} disabled={!ready} loading={erase.isPending} onPress={() => erase.mutate()} />
        <Button variant="danger" label={t('privacy.deleteAccount')} disabled={!ready} loading={deleteAccount.isPending} onPress={() => deleteAccount.mutate()} />
      </Card>
    </Screen>
  );
}
