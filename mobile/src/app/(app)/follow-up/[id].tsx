import { useMutation, useQuery } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { Alert } from 'react-native';
import { useTranslation } from 'react-i18next';

import { followUpApi } from '../../../api/endpoints';
import { invalidateRecords, keys } from '../../../api/queries';
import { Body, Button, Card, Chip, ErrorView, Field, InlineError, Loading, Row, Screen, SectionTitle, Title, Wrap } from '../../../components/ui';
import { addDays, formatDate, isValidISODate, today } from '../../../utils/date';

export default function FollowUpDetailScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { t, i18n } = useTranslation();
  const [note, setNote] = useState('');
  const [newDate, setNewDate] = useState('');
  const detail = useQuery({ queryKey: keys.followUp(id), queryFn: () => followUpApi.get(id) });

  const act = useMutation({
    mutationFn: async (fn: (version: number) => Promise<unknown>) => fn(detail.data!.followUp.version),
    onSuccess: async () => {
      setNote('');
      setNewDate('');
      await invalidateRecords();
    },
  });

  if (detail.isPending) {
    return <Loading />;
  }
  if (detail.isError) {
    return <ErrorView error={detail.error} onRetry={() => void detail.refetch()} />;
  }
  const f = detail.data.followUp;
  const closed = f.status === 'COMPLETED' || f.status === 'CANCELLED';

  return (
    <Screen refreshing={detail.isFetching} onRefresh={() => void detail.refetch()}>
      <Title>{f.title}</Title>
      <Wrap>
        <Chip label={t(`status.${f.status}`)} />
        <Chip label={t(`priority.${f.priority}`)} tone={f.priority === 'CRITICAL' ? 'danger' : f.priority === 'HIGH' ? 'warning' : undefined} />
        {f.overdue ? <Chip label={t('followUps.overdue')} tone="danger" /> : null}
        {f.recurrence !== 'NONE' ? <Chip label={t(`recurrence.${f.recurrence}`)} /> : null}
      </Wrap>
      {f.description ? <Body>{f.description}</Body> : null}
      <Body muted>{`${t('followUps.dueDate')}: ${f.dueDate ? formatDate(f.dueDate, i18n.language) : t('followUps.noDueDate')}`}</Body>
      {f.deadlineChanged && f.originalDueDate ? <Body muted>{`${t('followUps.deadlineChanged')}: ${formatDate(f.originalDueDate, i18n.language)}`}</Body> : null}
      {f.teamMemberName ? <Body muted>{`${t('followUps.member')}: ${f.teamMemberName}`}</Body> : null}

      {closed ? (
        <Button variant="secondary" label={t('followUps.reopen')} onPress={() => act.mutate((v) => followUpApi.reopen(id, v))} loading={act.isPending} />
      ) : (
        <>
          <Button label={t('followUps.complete')} testID="follow-up-complete" loading={act.isPending}
            onPress={() => act.mutate((v) => followUpApi.complete(id, v, note.trim() || undefined))} />
          <Wrap>
            {f.status !== 'IN_PROGRESS' ? <Button compact variant="secondary" label={t('followUps.inProgress')} onPress={() => act.mutate((v) => followUpApi.setStatus(id, v, 'IN_PROGRESS'))} /> : null}
            {f.status !== 'WAITING_FOR_RESPONSE' ? <Button compact variant="secondary" label={t('followUps.waiting')} onPress={() => act.mutate((v) => followUpApi.setStatus(id, v, 'WAITING_FOR_RESPONSE'))} /> : null}
            <Button compact variant="secondary" label={t('followUps.snooze')} onPress={() => {
              const until = new Date(Date.now() + 86_400_000).toISOString();
              act.mutate((v) => followUpApi.snooze(id, v, until));
            }} />
            <Button compact variant="secondary" label={t('common.edit')} onPress={() => router.push({ pathname: '/follow-up/edit', params: { id } })} />
          </Wrap>
          <Card>
            <Field label={t('followUps.newDueDate')} placeholder="YYYY-MM-DD" value={newDate} onChangeText={setNewDate} autoCapitalize="none" />
            <Wrap>
              <Chip label="+1" onPress={() => setNewDate(addDays(f.dueDate ?? today(), 1))} />
              <Chip label="+7" onPress={() => setNewDate(addDays(f.dueDate ?? today(), 7))} />
            </Wrap>
            <Button compact variant="secondary" label={t('followUps.reschedule')} disabled={!isValidISODate(newDate)}
              onPress={() => act.mutate((v) => followUpApi.reschedule(id, v, newDate, note.trim() || undefined))} />
          </Card>
        </>
      )}

      <Field label={t('followUps.addNote')} placeholder={t('followUps.notePlaceholder')} value={note} onChangeText={setNote} multiline />
      <Button compact variant="secondary" label={t('followUps.addNote')} disabled={!note.trim()} onPress={() => act.mutate(() => followUpApi.addNote(id, note.trim()))} />
      <InlineError error={act.error} />

      <SectionTitle>{t('followUps.history')}</SectionTitle>
      {detail.data.history.map((h) => (
        <Row key={h.id} style={{ alignItems: 'flex-start' }}>
          <Body muted style={{ width: 96 }}>{formatDate(h.createdAt, i18n.language)}</Body>
          <Body style={{ flex: 1 }}>
            {[h.toStatus ? t(`status.${h.toStatus}`) : null, h.toDueDate ? `→ ${formatDate(h.toDueDate, i18n.language)}` : null, h.note]
              .filter(Boolean).join(' · ') || h.eventType}
          </Body>
        </Row>
      ))}

      <Button variant="danger" label={t('common.delete')} onPress={() => Alert.alert(t('followUps.deleteConfirm'), undefined, [
        { text: t('common.cancel'), style: 'cancel' },
        { text: t('common.delete'), style: 'destructive', onPress: () => act.mutate(async () => { await followUpApi.remove(id); router.back(); }) },
      ])} />
    </Screen>
  );
}
