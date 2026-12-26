import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useEffect } from 'react';
import { Alert, View } from 'react-native';
import { Controller, useFieldArray, useForm } from 'react-hook-form';
import { useTranslation } from 'react-i18next';
import { z } from 'zod';

import { achievementApi } from '../../../api/endpoints';
import { invalidateRecords, keys, useActiveTeam } from '../../../api/queries';
import { IMPACT_CATEGORIES, ImpactCategory } from '../../../api/types';
import { blankToNull, DateField, FormField } from '../../../components/form';
import { Button, Card, InlineError, Loading, MultiChoice, Notice, Row, Screen, SectionTitle, Toggle } from '../../../components/ui';
import { today } from '../../../utils/date';
import { useIdempotencyKey } from '../../../utils/useIdempotencyKey';
import { optionalText, requiredDate, requiredText } from '../../../utils/validation';

const MISSING_KEY: Record<string, string> = {
  PROBLEM: 'problem', ACTIONS: 'actions', RESULT: 'result', MANAGER_CONTRIBUTION: 'managerContribution',
  TEAM_CONTRIBUTION: 'teamContribution', METRICS: 'metrics', IMPACT_CATEGORIES: 'impactCategories', EVIDENCE: 'evidence',
};

const schema = z.object({
  title: requiredText(200),
  description: requiredText(8000),
  achievedOn: requiredDate,
  projectReference: optionalText(120),
  problem: optionalText(4000),
  challenges: optionalText(4000),
  actions: optionalText(4000),
  teamContribution: optionalText(4000),
  managerContribution: optionalText(4000),
  result: optionalText(4000),
  evidence: optionalText(4000),
  impactCategories: z.array(z.string()),
  metrics: z.array(z.object({ name: requiredText(120), value: requiredText(60), unit: optionalText(40) })),
  teamMemberIds: z.array(z.string()),
  includeInReport: z.boolean(),
});
type Values = z.infer<typeof schema>;

export default function AchievementEditScreen() {
  const { id } = useLocalSearchParams<{ id?: string }>();
  const { t } = useTranslation();
  const idempotencyKey = useIdempotencyKey();
  const team = useActiveTeam();
  const existing = useQuery({ queryKey: keys.achievement(id ?? ''), queryFn: () => achievementApi.get(id!), enabled: !!id });
  const { control, handleSubmit, reset } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      title: '', description: '', achievedOn: today(), projectReference: '', problem: '', challenges: '', actions: '',
      teamContribution: '', managerContribution: '', result: '', evidence: '', impactCategories: [], metrics: [],
      teamMemberIds: [], includeInReport: true,
    },
  });
  const metrics = useFieldArray({ control, name: 'metrics' });

  useEffect(() => {
    const a = existing.data;
    if (a) {
      reset({
        title: a.title, description: a.description, achievedOn: a.achievedOn, projectReference: a.projectReference ?? '',
        problem: a.problem ?? '', challenges: a.challenges ?? '', actions: a.actions ?? '', teamContribution: a.teamContribution ?? '',
        managerContribution: a.managerContribution ?? '', result: a.result ?? '', evidence: a.evidence ?? '',
        impactCategories: a.impactCategories, metrics: a.metrics.map((m) => ({ name: m.name, value: m.value, unit: m.unit ?? '' })),
        teamMemberIds: a.teamMemberIds, includeInReport: a.includeInReport,
      });
    }
  }, [existing.data, reset]);

  const save = useMutation({
    mutationFn: (v: Values) => {
      const body = {
        ...blankToNull(v), title: v.title.trim(), description: v.description.trim(), achievedOn: v.achievedOn,
        impactCategories: v.impactCategories as ImpactCategory[],
        metrics: v.metrics.map((m) => ({ name: m.name.trim(), value: m.value.trim(), unit: m.unit?.trim() || null })),
        teamMemberIds: v.teamMemberIds, includeInReport: v.includeInReport, version: existing.data?.version ?? null,
      };
      return id ? achievementApi.update(id, body) : achievementApi.create(body, idempotencyKey);
    },
    onSuccess: async () => {
      await invalidateRecords();
      router.back();
    },
  });
  const remove = useMutation({
    mutationFn: () => achievementApi.remove(id!),
    onSuccess: async () => {
      await invalidateRecords();
      router.back();
    },
  });

  if ((id && existing.isPending) || team.isPending) {
    return <Loading />;
  }

  return (
    <Screen>
      {existing.data && existing.data.missingInformation.length > 0 ? (
        <Notice tone="warning">{`${t('achievements.missingInfo')}: ${existing.data.missingInformation.map((f) => t(`achievements.${MISSING_KEY[f] ?? f}`, { defaultValue: f })).join(', ')}`}</Notice>
      ) : null}
      <FormField control={control} name="title" label={t('achievements.titleField')} />
      <FormField control={control} name="description" label={t('achievements.description')} multiline />
      <DateField control={control} name="achievedOn" label={t('achievements.date')} quick={false} />
      <FormField control={control} name="problem" label={t('achievements.problem')} multiline />
      <FormField control={control} name="actions" label={t('achievements.actions')} multiline />
      <FormField control={control} name="result" label={t('achievements.result')} multiline />
      <FormField control={control} name="teamContribution" label={t('achievements.teamContribution')} multiline />
      <FormField control={control} name="managerContribution" label={t('achievements.managerContribution')} multiline />
      <FormField control={control} name="evidence" label={t('achievements.evidence')} multiline />
      <FormField control={control} name="projectReference" label={t('observations.project')} hint={t('common.optional')} />
      <Controller control={control} name="impactCategories" render={({ field }) => (
        <MultiChoice label={t('achievements.impactCategories')} options={IMPACT_CATEGORIES} values={field.value as ImpactCategory[]}
          onChange={field.onChange} labelFor={(c) => t(`impact.${c}`)} />
      )} />
      <Controller control={control} name="teamMemberIds" render={({ field }) => (
        <MultiChoice label={t('achievements.members')} options={(team.data ?? []).map((m) => m.id)} values={field.value}
          onChange={field.onChange} labelFor={(mid) => team.data?.find((m) => m.id === mid)?.fullName ?? t('common.none')} />
      )} />
      <SectionTitle>{t('achievements.metrics')}</SectionTitle>
      {metrics.fields.map((f, idx) => (
        <Card key={f.id}>
          <FormField control={control} name={`metrics.${idx}.name`} label={t('achievements.metricName')} />
          <Row>
            <View style={{ flex: 1 }}><FormField control={control} name={`metrics.${idx}.value`} label={t('achievements.metricValue')} /></View>
            <View style={{ flex: 1 }}><FormField control={control} name={`metrics.${idx}.unit`} label={t('achievements.metricUnit')} /></View>
          </Row>
          <Button compact variant="ghost" label={t('common.delete')} onPress={() => metrics.remove(idx)} />
        </Card>
      ))}
      <Button compact variant="secondary" label={t('achievements.addMetric')} onPress={() => metrics.append({ name: '', value: '', unit: '' })} />
      <Controller control={control} name="includeInReport" render={({ field }) => (
        <Toggle label={t('agenda.includeInReport')} value={field.value} onChange={field.onChange} />
      )} />
      <InlineError error={save.error ?? remove.error} />
      <Button label={t('common.save')} loading={save.isPending} onPress={handleSubmit((v) => save.mutate(v))} />
      {id ? (
        <>
          <Button variant="secondary" label={t('achievements.narrative')}
            onPress={() => router.push({ pathname: '/reports/new', params: { type: 'ACHIEVEMENT_NARRATIVE', achievementId: id } })} />
          <Button variant="danger" label={t('common.delete')} onPress={() => Alert.alert(t('achievements.deleteConfirm'), undefined, [
            { text: t('common.cancel'), style: 'cancel' },
            { text: t('common.delete'), style: 'destructive', onPress: () => remove.mutate() },
          ])} />
        </>
      ) : null}
    </Screen>
  );
}
