import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useEffect, useState } from 'react';
import { Alert } from 'react-native';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { useTranslation } from 'react-i18next';
import { z } from 'zod';

import { strategyApi } from '../../../api/endpoints';
import { invalidateRecords, keys } from '../../../api/queries';
import type { Audience, IdeaStatus, TimeHorizon } from '../../../api/types';
import { blankToNull, FormField } from '../../../components/form';
import { Body, Button, Card, Choice, Field, InlineError, Loading, Screen, Toggle } from '../../../components/ui';
import { isValidISODate, today } from '../../../utils/date';
import { parseTags } from '../../../utils/tags';
import { useIdempotencyKey } from '../../../utils/useIdempotencyKey';
import { optionalText, requiredText } from '../../../utils/validation';

const HORIZONS: TimeHorizon[] = ['THREE_TO_SIX_MONTHS', 'ONE_YEAR', 'ONE_TO_THREE_YEARS'];
const AUDIENCES: Audience[] = ['PERSONAL', 'TEAM', 'DIRECT_MANAGER', 'SENIOR_MANAGEMENT'];
const STATUSES: IdeaStatus[] = ['IDEA', 'UNDER_EVALUATION', 'PLANNED', 'IN_PROGRESS', 'IMPLEMENTED'];

const schema = z.object({
  title: requiredText(200),
  description: requiredText(8000),
  currentProblem: optionalText(4000),
  desiredState: optionalText(4000),
  strategicObjective: optionalText(1000),
  timeHorizon: z.enum(['THREE_TO_SIX_MONTHS', 'ONE_YEAR', 'ONE_TO_THREE_YEARS']),
  targetAudience: z.enum(['PERSONAL', 'TEAM', 'DIRECT_MANAGER', 'SENIOR_MANAGEMENT']),
  status: z.enum(['IDEA', 'UNDER_EVALUATION', 'PLANNED', 'IN_PROGRESS', 'IMPLEMENTED', 'ARCHIVED']),
  expectedBenefits: optionalText(4000),
  risks: optionalText(4000),
  dependencies: optionalText(4000),
  tags: z.string().max(600),
  includeInReport: z.boolean(),
});
type Values = z.infer<typeof schema>;

export default function StrategyEditScreen() {
  const { id } = useLocalSearchParams<{ id?: string }>();
  const { t } = useTranslation();
  const idempotencyKey = useIdempotencyKey();
  const [actualResult, setActualResult] = useState('');
  const [achievedOn, setAchievedOn] = useState(today());
  const existing = useQuery({ queryKey: keys.idea(id ?? ''), queryFn: () => strategyApi.get(id!), enabled: !!id });
  const { control, handleSubmit, reset } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      title: '', description: '', currentProblem: '', desiredState: '', strategicObjective: '', timeHorizon: 'ONE_YEAR',
      targetAudience: 'DIRECT_MANAGER', status: 'IDEA', expectedBenefits: '', risks: '', dependencies: '', tags: '', includeInReport: false,
    },
  });

  const status = useWatch({ control, name: 'status' });

  useEffect(() => {
    const i = existing.data;
    if (i) {
      reset({
        title: i.title, description: i.description, currentProblem: i.currentProblem ?? '', desiredState: i.desiredState ?? '',
        strategicObjective: i.strategicObjective ?? '', timeHorizon: i.timeHorizon ?? 'ONE_YEAR', targetAudience: i.targetAudience ?? 'DIRECT_MANAGER',
        status: i.status, expectedBenefits: i.expectedBenefits ?? '', risks: i.risks ?? '', dependencies: i.dependencies ?? '',
        tags: i.tags.join(', '), includeInReport: i.includeInReport,
      });
    }
  }, [existing.data, reset]);

  const save = useMutation({
    mutationFn: (v: Values) => {
      const i = existing.data;
      const body = {
        ...blankToNull(v), title: v.title.trim(), description: v.description.trim(), timeHorizon: v.timeHorizon,
        targetAudience: v.targetAudience, status: v.status, tags: parseTags(v.tags), includeInReport: v.includeInReport,
        currentState: i?.currentState ?? null, projectReference: i?.projectReference ?? null, achievementIds: i?.achievementIds ?? [],
        version: i?.version ?? null,
      };
      return id ? strategyApi.update(id, body) : strategyApi.create(body, idempotencyKey);
    },
    onSuccess: async () => {
      await invalidateRecords();
      router.back();
    },
  });
  const convert = useMutation({
    mutationFn: () => strategyApi.convertToAchievement(id!, { confirmation: 'CONFIRM', achievedOn, actualResult: actualResult.trim() }),
    onSuccess: async (a) => {
      await invalidateRecords();
      router.replace({ pathname: '/achievements/edit', params: { id: a.id } });
    },
  });
  const remove = useMutation({
    mutationFn: () => strategyApi.remove(id!),
    onSuccess: async () => {
      await invalidateRecords();
      router.back();
    },
  });

  if (id && existing.isPending) {
    return <Loading />;
  }

  return (
    <Screen>
      <FormField control={control} name="title" label={t('strategy.titleField')} />
      <FormField control={control} name="description" label={t('strategy.description')} multiline />
      <FormField control={control} name="currentProblem" label={t('strategy.currentProblem')} multiline />
      <FormField control={control} name="desiredState" label={t('strategy.desiredState')} multiline />
      <FormField control={control} name="strategicObjective" label={t('strategy.objective')} />
      <Controller control={control} name="timeHorizon" render={({ field }) => (
        <Choice label={t('strategy.horizon')} options={HORIZONS} value={field.value} onChange={(v) => v && field.onChange(v)} labelFor={(h) => t(`horizon.${h}`)} />
      )} />
      <Controller control={control} name="targetAudience" render={({ field }) => (
        <Choice label={t('strategy.audience')} options={AUDIENCES} value={field.value} onChange={(v) => v && field.onChange(v)} labelFor={(a) => t(`audience.${a}`)} />
      )} />
      <Controller control={control} name="status" render={({ field }) => (
        <Choice label={t('strategy.status')} options={STATUSES} value={field.value} onChange={(v) => v && field.onChange(v)} labelFor={(s) => t(`ideaStatus.${s}`)} />
      )} />
      <FormField control={control} name="expectedBenefits" label={t('strategy.benefits')} multiline />
      <FormField control={control} name="risks" label={t('strategy.risks')} multiline />
      <FormField control={control} name="dependencies" label={t('strategy.dependencies')} multiline />
      <FormField control={control} name="tags" label={t('strategy.tags')} autoCapitalize="none" />
      <Controller control={control} name="includeInReport" render={({ field }) => (
        <Toggle label={t('agenda.includeInReport')} value={field.value} onChange={field.onChange} />
      )} />
      <InlineError error={save.error ?? remove.error} />
      <Button label={t('common.save')} loading={save.isPending} onPress={handleSubmit((v) => save.mutate(v))} />
      {id ? (
        <>
          <Button variant="secondary" label={t('strategy.analyze')}
            onPress={() => router.push({ pathname: '/reports/new', params: { type: 'STRATEGY_ANALYSIS', strategicIdeaId: id } })} />
          {status === 'IMPLEMENTED' && existing.data?.status === 'IMPLEMENTED' ? (
            <Card>
              <Body>{t('strategy.convertPrompt')}</Body>
              <Field label={t('strategy.actualResult')} value={actualResult} onChangeText={setActualResult} multiline />
              <Field label={t('achievements.date')} value={achievedOn} onChangeText={setAchievedOn} autoCapitalize="none" />
              <Button label={t('strategy.convert')} disabled={!actualResult.trim() || !isValidISODate(achievedOn)} loading={convert.isPending} onPress={() => convert.mutate()} />
              <InlineError error={convert.error} />
            </Card>
          ) : null}
          <Button variant="danger" label={t('common.delete')} onPress={() => Alert.alert(t('strategy.deleteConfirm'), undefined, [
            { text: t('common.cancel'), style: 'cancel' },
            { text: t('common.delete'), style: 'destructive', onPress: () => remove.mutate() },
          ])} />
        </>
      ) : null}
    </Screen>
  );
}
