import { useMutation, useQuery } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { Alert, Share } from 'react-native';
import { useTranslation } from 'react-i18next';

import { reportApi } from '../../../api/endpoints';
import { invalidateRecords, keys, queryClient } from '../../../api/queries';
import { Body, Button, Card, Chip, ErrorView, Field, InlineError, Loading, Notice, Screen, SectionTitle, Title, Wrap } from '../../../components/ui';
import { formatDate } from '../../../utils/date';

const REFINE_OPTIONS = [
  'MORE_CONCISE', 'MORE_PROFESSIONAL', 'EXECUTIVE_ORIENTED', 'MORE_CONSTRUCTIVE', 'EMPHASIZE_BUSINESS_VALUE',
  'EMPHASIZE_TEAM_CONTRIBUTION', 'REMOVE_EXAGGERATION', 'IMPROVE_CLARITY', 'PRESENTATION_BULLETS', 'VERBAL_UPDATE',
] as const;

export default function ReportDetailScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { t, i18n } = useTranslation();
  const [editing, setEditing] = useState<string | null>(null);
  const [refined, setRefined] = useState<{ text: string; simulated: boolean } | null>(null);
  const report = useQuery({ queryKey: keys.report(id), queryFn: () => reportApi.get(id) });

  const onUpdated = async () => {
    setEditing(null);
    setRefined(null);
    await queryClient.invalidateQueries({ queryKey: keys.report(id) });
    await invalidateRecords();
  };
  const review = useMutation({ mutationFn: () => reportApi.review(id), onSuccess: onUpdated });
  const regenerate = useMutation({ mutationFn: () => reportApi.regenerate(id), onSuccess: onUpdated });
  const archive = useMutation({ mutationFn: () => reportApi.archive(id), onSuccess: onUpdated });
  const saveContent = useMutation({
    mutationFn: (v: { content: string; origin: 'EDITED' | 'REFINED' }) =>
      reportApi.updateContent(id, { title: report.data!.summary.title, content: v.content, origin: v.origin, version: report.data!.summary.version }),
    onSuccess: onUpdated,
  });
  const refine = useMutation({
    mutationFn: (instruction: string) => reportApi.refine(id, instruction, report.data!.content),
    onSuccess: (r) => setRefined({ text: r.refined, simulated: r.simulated }),
  });
  const remove = useMutation({
    mutationFn: () => reportApi.remove(id),
    onSuccess: async () => {
      await invalidateRecords();
      router.back();
    },
  });

  if (report.isPending) {
    return <Loading />;
  }
  if (report.isError) {
    return <ErrorView error={report.error} onRetry={() => void report.refetch()} />;
  }
  const r = report.data;
  const s = r.summary;
  const archived = s.status === 'ARCHIVED';

  const exportReport = async () => {
    const out = await reportApi.export(id);
    await Share.share({ title: out.fileName, message: out.content });
  };

  return (
    <Screen refreshing={report.isFetching} onRefresh={() => void report.refetch()}>
      <Title>{s.title}</Title>
      <Wrap>
        <Chip label={t(`reportType.${s.reportType}`)} />
        <Chip label={t(`reportStatus.${s.status}`)} tone={s.status === 'REVIEWED' ? 'success' : undefined} />
        {s.periodStart ? <Chip label={`${formatDate(s.periodStart, i18n.language)} – ${formatDate(s.periodEnd, i18n.language)}`} /> : null}
      </Wrap>
      {r.requiresReviewBeforeSharing ? <Notice tone="warning">{t('reports.reviewBeforeSharing')}</Notice> : null}
      {s.simulated ? <Notice>{t('reports.simulated')}</Notice> : s.aiGenerated && r.aiProvider ? (
        <Body muted>{t('reports.generatedBy', { provider: r.aiProvider, model: r.aiModel ?? '—' })}</Body>
      ) : null}
      {r.warnings.length > 0 ? (
        <Card>
          <Body style={{ fontWeight: '600' }}>{t('reports.warnings')}</Body>
          {r.warnings.map((w) => <Body key={w}>• {t(`coverage.${w}`, { defaultValue: w })}</Body>)}
        </Card>
      ) : null}

      {editing !== null ? (
        <Card>
          <Field label={t('reports.editContent')} value={editing} onChangeText={setEditing} multiline />
          <Button label={t('common.save')} loading={saveContent.isPending} onPress={() => saveContent.mutate({ content: editing, origin: 'EDITED' })} />
          <Button variant="ghost" label={t('common.cancel')} onPress={() => setEditing(null)} />
        </Card>
      ) : (
        <Card><Body selectable>{r.content}</Body></Card>
      )}

      {refined ? (
        <Card>
          <Body style={{ fontWeight: '600' }}>{t('coach.result')}</Body>
          {refined.simulated ? <Notice>{t('observations.simulatedNotice')}</Notice> : null}
          <Body selectable>{refined.text}</Body>
          <Button compact label={t('observations.useRefined')} loading={saveContent.isPending}
            onPress={() => saveContent.mutate({ content: refined.text, origin: 'REFINED' })} />
          <Button compact variant="ghost" label={t('common.cancel')} onPress={() => setRefined(null)} />
        </Card>
      ) : null}

      <InlineError error={review.error ?? regenerate.error ?? saveContent.error ?? refine.error ?? archive.error ?? remove.error} />

      {!archived ? (
        <>
          <Wrap>
            {s.status !== 'REVIEWED' ? <Button compact label={t('reports.review')} loading={review.isPending} onPress={() => review.mutate()} testID="report-review" /> : null}
            <Button compact variant="secondary" label={t('reports.editContent')} onPress={() => setEditing(r.content)} />
            {s.aiGenerated ? <Button compact variant="secondary" label={t('reports.regenerate')} loading={regenerate.isPending} onPress={() => regenerate.mutate()} /> : null}
            <Button compact variant="secondary" label={t('reports.export')} onPress={() => void exportReport()} />
          </Wrap>
          <SectionTitle>{t('reports.refine')}</SectionTitle>
          <Wrap>
            {REFINE_OPTIONS.map((o) => <Chip key={o} label={t(`refine.${o}`)} onPress={() => refine.mutate(o)} />)}
          </Wrap>
          {refine.isPending ? <Loading /> : null}
        </>
      ) : null}

      {r.references.length > 0 ? (
        <>
          <SectionTitle>{t('reports.references')}</SectionTitle>
          {r.references.map((ref) => (
            <Body key={`${ref.sourceType}-${ref.sourceId}`} muted>{`${ref.label}${ref.date ? ` · ${formatDate(ref.date, i18n.language)}` : ''}`}</Body>
          ))}
        </>
      ) : null}

      <SectionTitle>{t('reports.versions')}</SectionTitle>
      {r.versions.map((v) => <Body key={v.versionNumber} muted>{`v${v.versionNumber} · ${v.origin} · ${formatDate(v.createdAt, i18n.language)}`}</Body>)}

      {!archived ? <Button variant="secondary" label={t('common.archive')} onPress={() => archive.mutate()} /> : null}
      <Button variant="danger" label={t('common.delete')} onPress={() => Alert.alert(t('reports.deleteConfirm'), undefined, [
        { text: t('common.cancel'), style: 'cancel' },
        { text: t('common.delete'), style: 'destructive', onPress: () => remove.mutate() },
      ])} />
    </Screen>
  );
}
