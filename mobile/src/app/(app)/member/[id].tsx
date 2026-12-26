import { useMutation, useQuery } from '@tanstack/react-query';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { Alert } from 'react-native';
import { useTranslation } from 'react-i18next';

import { meetingApi, observationApi, teamApi } from '../../../api/endpoints';
import { invalidateRecords, keys } from '../../../api/queries';
import { ObservationRow } from '../../../components/rows';
import { Body, Button, Card, Chip, Empty, ErrorView, Field, InlineError, Loading, Notice, Row, Screen, SectionTitle, Title, Wrap } from '../../../components/ui';
import { MemberTasks } from '../../../team/MemberTasks';
import { formatDate } from '../../../utils/date';

export default function MemberDetailScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { t, i18n } = useTranslation();
  const [confirmName, setConfirmName] = useState('');
  const detail = useQuery({ queryKey: keys.member(id), queryFn: () => teamApi.get(id) });
  const coverage = useQuery({ queryKey: keys.coverage(id), queryFn: () => observationApi.coverage(id) });
  const observations = useQuery({
    queryKey: keys.observations({ teamMemberId: id }),
    queryFn: () => observationApi.search({ teamMemberId: id, size: 20 }),
  });
  const meetings = useQuery({ queryKey: keys.meetings(id), queryFn: () => meetingApi.list(id) });

  const archive = useMutation({
    mutationFn: () => teamApi.archive(id),
    onSuccess: () => invalidateRecords(),
  });
  const restore = useMutation({ mutationFn: () => teamApi.restore(id), onSuccess: () => invalidateRecords() });
  const purge = useMutation({
    mutationFn: () => teamApi.permanentDelete(id, confirmName),
    onSuccess: async () => {
      await invalidateRecords();
      router.back();
    },
  });

  if (detail.isPending) {
    return <Loading />;
  }
  if (detail.isError) {
    return <ErrorView error={detail.error} onRetry={() => void detail.refetch()} />;
  }
  const m = detail.data.member;
  const cov = coverage.data;

  return (
    <Screen refreshing={detail.isFetching} onRefresh={() => { void detail.refetch(); void coverage.refetch(); void observations.refetch(); }}>
      <Stack.Screen options={{ title: m.displayName || m.firstName }} />
      <Title>{m.fullName}</Title>
      <Body muted>{[m.customTitle || t(`roles.${m.role}`), m.seniority ? t(`seniority.${m.seniority}`) : null].filter(Boolean).join(' · ')}</Body>
      {m.joinedOn ? <Body muted>{`${t('team.joinedOn')}: ${formatDate(m.joinedOn, i18n.language)}`}</Body> : null}
      {m.profileNotes ? <Card><Body>{m.profileNotes}</Body></Card> : null}

      {m.status === 'ACTIVE' ? (
        <Wrap>
          <Button compact label={t('team.assignTask')} onPress={() => router.push({ pathname: '/member/assign', params: { memberId: m.id } })} testID="member-assign-task" />
          <Button compact variant="secondary" label={t('team.newObservation')} onPress={() => router.push({ pathname: '/observations/edit', params: { memberId: m.id } })} testID="member-add-observation" />
          <Button compact variant="secondary" label={t('team.prepareReport')} onPress={() => router.push({ pathname: '/reports/new', params: { type: 'ONE_TO_ONE_PREP', memberId: m.id } })} />
          <Button compact variant="secondary" label={t('common.edit')} onPress={() => router.push({ pathname: '/member/edit', params: { id: m.id } })} />
        </Wrap>
      ) : null}

      <MemberTasks memberId={m.id} />

      <SectionTitle>{t('team.coverage')}</SectionTitle>
      {cov ? (
        <Card>
          <Body>{t('team.totalObservations', { count: cov.totalObservations })}</Body>
          {cov.mostRecentObservation ? <Body muted>{t('team.lastObservation', { date: formatDate(cov.mostRecentObservation, i18n.language) })}</Body> : null}
          <Wrap>
            {(['POSITIVE', 'NEUTRAL', 'NEGATIVE'] as const).map((s) => (
              <Chip key={s} label={`${t(`sentiment.${s}`)}: ${cov.sentimentDistribution[s] ?? 0}`} />
            ))}
          </Wrap>
          {cov.warnings.map((w) => <Notice key={w} tone="warning">{t(`coverage.${w}`, { defaultValue: w })}</Notice>)}
        </Card>
      ) : null}

      <SectionTitle>{t('team.observations')}</SectionTitle>
      {observations.data?.items.length === 0 ? <Empty /> : null}
      {observations.data?.items.map((o) => <ObservationRow key={o.id} item={o} showMember={false} />)}

      <SectionTitle>{t('team.meetingNotes')}</SectionTitle>
      {meetings.data?.length === 0 ? <Empty /> : null}
      {meetings.data?.map((n) => (
        <Card key={n.id}>
          <Row><Body style={{ fontWeight: '600', flex: 1 }}>{n.title || t('team.meetingNotes')}</Body><Body muted>{formatDate(n.meetingDate, i18n.language)}</Body></Row>
          <Body numberOfLines={4}>{n.notes}</Body>
        </Card>
      ))}

      <SectionTitle>{t('team.roleHistory')}</SectionTitle>
      {detail.data.roleHistory.map((h) => (
        <Body key={h.recordedAt} muted>{`${formatDate(h.effectiveFrom, i18n.language)} · ${t(`roles.${h.role}`)}${h.seniority ? ` · ${t(`seniority.${h.seniority}`)}` : ''}`}</Body>
      ))}

      {m.status === 'ACTIVE' ? (
        <Button variant="danger" label={t('common.archive')} loading={archive.isPending}
          onPress={() => Alert.alert(t('team.archiveConfirm', { name: m.fullName }), undefined, [
            { text: t('common.cancel'), style: 'cancel' },
            { text: t('common.archive'), style: 'destructive', onPress: () => archive.mutate() },
          ])} />
      ) : (
        <Card>
          <Button variant="secondary" label={t('common.restore')} loading={restore.isPending} onPress={() => restore.mutate()} />
          <Body muted>{t('team.permanentDeletePrompt', { name: m.fullName })}</Body>
          <Field label={t('team.permanentDelete')} value={confirmName} onChangeText={setConfirmName} autoCapitalize="words" />
          <Button variant="danger" label={t('team.permanentDelete')} disabled={confirmName.trim() !== m.fullName} loading={purge.isPending} onPress={() => purge.mutate()} />
        </Card>
      )}
      <InlineError error={archive.error ?? restore.error ?? purge.error} />
    </Screen>
  );
}
