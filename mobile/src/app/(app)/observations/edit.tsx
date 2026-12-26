import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useEffect, useState } from 'react';
import { Alert } from 'react-native';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { useTranslation } from 'react-i18next';
import { z } from 'zod';

import { aiApi, observationApi } from '../../../api/endpoints';
import { invalidateRecords, keys, useActiveTeam, useCompetencies } from '../../../api/queries';
import type { Sentiment } from '../../../api/types';
import { blankToNull, DateField, FormField, MemberPicker } from '../../../components/form';
import { Body, Button, Card, Choice, InlineError, Loading, MultiChoice, Notice, Screen } from '../../../components/ui';
import { today } from '../../../utils/date';
import { useIdempotencyKey } from '../../../utils/useIdempotencyKey';
import { optionalText, requiredDate, requiredText } from '../../../utils/validation';
import { competencyLabel } from '../../../i18n/labels';

const SENTIMENTS: Sentiment[] = ['POSITIVE', 'NEUTRAL', 'NEGATIVE'];

const schema = z.object({
  teamMemberId: z.string().min(1, 'common.required'),
  observedOn: requiredDate,
  title: requiredText(200),
  originalText: requiredText(8000),
  refinedText: optionalText(8000),
  sentiment: z.enum(['POSITIVE', 'NEGATIVE', 'NEUTRAL']),
  competencyIds: z.array(z.string()),
  projectReference: optionalText(120),
  context: optionalText(2000),
  businessImpact: optionalText(2000),
});
type Values = z.infer<typeof schema>;

export default function ObservationEditScreen() {
  const { id, memberId } = useLocalSearchParams<{ id?: string; memberId?: string }>();
  const { t, i18n } = useTranslation();
  const idempotencyKey = useIdempotencyKey();
  const team = useActiveTeam();
  const competencies = useCompetencies();
  const existing = useQuery({ queryKey: keys.observation(id ?? ''), queryFn: () => observationApi.get(id!), enabled: !!id });
  const [suggestion, setSuggestion] = useState<{ text: string; simulated: boolean } | null>(null);

  const { control, handleSubmit, reset, setValue } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      teamMemberId: memberId ?? '', observedOn: today(), title: '', originalText: '', refinedText: '', sentiment: 'NEUTRAL',
      competencyIds: [], projectReference: '', context: '', businessImpact: '',
    },
  });

  useEffect(() => {
    const o = existing.data;
    if (o) {
      reset({
        teamMemberId: o.teamMemberId, observedOn: o.observedOn, title: o.title ?? '', originalText: o.originalText,
        refinedText: o.refinedText ?? '', sentiment: o.sentiment, competencyIds: o.competencyIds,
        projectReference: o.projectReference ?? '', context: o.context ?? '', businessImpact: o.businessImpact ?? '',
      });
    }
  }, [existing.data, reset]);

  const [memberId_, originalText, refinedText] = useWatch({ control, name: ['teamMemberId', 'originalText', 'refinedText'] });
  const selectedMember = team.data?.find((m) => m.id === memberId_);
  const applicable = (competencies.data ?? []).filter((c) => !c.archived && (!c.applicableRole || c.applicableRole === selectedMember?.role));

  const save = useMutation({
    mutationFn: (v: Values) => {
      const body = { ...blankToNull(v), competencyIds: v.competencyIds, version: existing.data?.version ?? null };
      return id ? observationApi.update(id, body) : observationApi.create(body, idempotencyKey);
    },
    onSuccess: async () => {
      await invalidateRecords();
      router.back();
    },
  });
  const refine = useMutation({
    mutationFn: () => aiApi.refine(originalText, 'MORE_CONSTRUCTIVE', i18n.language === 'en' ? 'en' : 'tr'),
    onSuccess: (r) => setSuggestion({ text: r.refined, simulated: r.simulated }),
  });
  const remove = useMutation({
    mutationFn: () => observationApi.remove(id!),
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
      <Controller control={control} name="teamMemberId" render={({ field, fieldState }) => (
        <>
          <MemberPicker label={t('observations.member')} members={team.data ?? []} value={field.value} onChange={(v) => field.onChange(v ?? '')} />
          {fieldState.error ? <Body style={{ color: '#B42318' }}>{t('common.required')}</Body> : null}
        </>
      )} />
      <DateField control={control} name="observedOn" label={t('observations.date')} quick={false} />
      <FormField control={control} name="title" label={t('observations.titleField')} testID="observation-title" />
      <FormField control={control} name="originalText" label={t('observations.text')} hint={t('observations.textHint')} multiline testID="observation-text" />
      <Button variant="secondary" compact label={t('observations.refine')} loading={refine.isPending} disabled={!originalText?.trim()} onPress={() => refine.mutate()} />
      <InlineError error={refine.error} />
      {suggestion ? (
        <Card>
          <Body muted>{t('observations.refined')}</Body>
          <Body>{suggestion.text}</Body>
          {suggestion.simulated ? <Notice>{t('observations.simulatedNotice')}</Notice> : null}
          <Button compact label={t('observations.useRefined')} onPress={() => { setValue('refinedText', suggestion.text); setSuggestion(null); }} />
        </Card>
      ) : null}
      {refinedText ? <FormField control={control} name="refinedText" label={t('observations.refined')} multiline /> : null}
      <Controller control={control} name="sentiment" render={({ field }) => (
        <Choice label={t('observations.sentiment')} options={SENTIMENTS} value={field.value} onChange={(v) => v && field.onChange(v)} labelFor={(s) => t(`sentiment.${s}`)} />
      )} />
      {applicable.length > 0 ? (
        <Controller control={control} name="competencyIds" render={({ field }) => (
          <MultiChoice label={t('observations.competencies')} options={applicable.map((c) => c.id)} values={field.value}
            onChange={field.onChange} labelFor={(cid) => competencyLabel(applicable.find((c) => c.id === cid), t)} />
        )} />
      ) : null}
      <FormField control={control} name="projectReference" label={t('observations.project')} hint={t('common.optional')} />
      <FormField control={control} name="context" label={t('observations.context')} multiline />
      <FormField control={control} name="businessImpact" label={t('observations.impact')} multiline />
      <InlineError error={save.error ?? remove.error} />
      <Button label={t('common.save')} loading={save.isPending} onPress={handleSubmit((v) => save.mutate(v))} testID="observation-save" />
      {id ? (
        <Button variant="danger" label={t('common.delete')} loading={remove.isPending} onPress={() => Alert.alert(t('observations.deleteConfirm'), undefined, [
          { text: t('common.cancel'), style: 'cancel' },
          { text: t('common.delete'), style: 'destructive', onPress: () => remove.mutate() },
        ])} />
      ) : null}
    </Screen>
  );
}
