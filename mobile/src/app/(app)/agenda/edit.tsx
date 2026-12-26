import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useEffect } from 'react';
import { Alert } from 'react-native';
import { Controller, useForm } from 'react-hook-form';
import { useTranslation } from 'react-i18next';
import { z } from 'zod';

import { agendaApi } from '../../../api/endpoints';
import { invalidateRecords, keys, useCategories } from '../../../api/queries';
import type { Priority, ProjectStatus } from '../../../api/types';
import { blankToNull, DateField, FormField } from '../../../components/form';
import { Button, Choice, InlineError, Loading, Screen, Toggle } from '../../../components/ui';
import { today } from '../../../utils/date';
import { useIdempotencyKey } from '../../../utils/useIdempotencyKey';
import { optionalDate, optionalText, requiredDate, requiredText } from '../../../utils/validation';
import { agendaCategoryLabel } from '../../../i18n/labels';

const STATUSES: ProjectStatus[] = ['NOT_STARTED', 'IN_PROGRESS', 'ON_TRACK', 'AT_RISK', 'DELAYED', 'COMPLETED'];
const PRIORITIES: Priority[] = ['NORMAL', 'HIGH', 'CRITICAL'];

const schema = z.object({
  categoryId: z.string().min(1, 'common.required'),
  title: requiredText(200),
  description: optionalText(4000),
  priority: z.enum(['NORMAL', 'HIGH', 'CRITICAL']),
  status: z.enum(['NOT_STARTED', 'IN_PROGRESS', 'ON_TRACK', 'AT_RISK', 'DELAYED', 'COMPLETED']),
  projectReference: optionalText(120),
  relevantDate: requiredDate,
  businessImpact: optionalText(2000),
  nextAction: optionalText(1000),
  targetDate: optionalDate,
  includeInReport: z.boolean(),
});
type Values = z.infer<typeof schema>;

export default function AgendaEditScreen() {
  const { id, date } = useLocalSearchParams<{ id?: string; date?: string }>();
  const { t } = useTranslation();
  const idempotencyKey = useIdempotencyKey();
  const categories = useCategories();
  const existing = useQuery({ queryKey: keys.agendaItem(id ?? ''), queryFn: () => agendaApi.get(id!), enabled: !!id });
  const { control, handleSubmit, reset } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      categoryId: '', title: '', description: '', priority: 'NORMAL', status: 'IN_PROGRESS', projectReference: '',
      relevantDate: date ?? today(), businessImpact: '', nextAction: '', targetDate: '', includeInReport: true,
    },
  });

  useEffect(() => {
    const i = existing.data;
    if (i) {
      reset({
        categoryId: i.categoryId, title: i.title, description: i.description ?? '', priority: i.priority ?? 'NORMAL',
        status: i.status ?? 'IN_PROGRESS', projectReference: i.projectReference ?? '', relevantDate: i.relevantDate,
        businessImpact: i.businessImpact ?? '', nextAction: i.nextAction ?? '', targetDate: i.targetDate ?? '', includeInReport: i.includeInReport,
      });
    }
  }, [existing.data, reset]);

  const save = useMutation({
    mutationFn: (v: Values) => {
      const i = existing.data;
      const body = {
        ...blankToNull(v), categoryId: v.categoryId, priority: v.priority, status: v.status, relevantDate: v.relevantDate,
        includeInReport: v.includeInReport, followUpId: i?.followUpId ?? null, achievementId: i?.achievementId ?? null,
        strategicIdeaId: i?.strategicIdeaId ?? null, version: i?.version ?? null,
      };
      return id ? agendaApi.update(id, body) : agendaApi.create(body, idempotencyKey);
    },
    onSuccess: async () => {
      await invalidateRecords();
      router.back();
    },
  });
  const remove = useMutation({
    mutationFn: () => agendaApi.remove(id!),
    onSuccess: async () => {
      await invalidateRecords();
      router.back();
    },
  });

  if ((id && existing.isPending) || categories.isPending) {
    return <Loading />;
  }
  const enabled = (categories.data ?? []).filter((c) => c.enabled);

  return (
    <Screen>
      <Controller control={control} name="categoryId" render={({ field }) => (
        <Choice label={t('agenda.category')} options={enabled.map((c) => c.id)} value={field.value} onChange={(v) => field.onChange(v ?? '')}
          labelFor={(cid) => agendaCategoryLabel(enabled.find((c) => c.id === cid), t)} />
      )} />
      <FormField control={control} name="title" label={t('agenda.titleField')} />
      <FormField control={control} name="description" label={t('agenda.description')} multiline />
      <Controller control={control} name="status" render={({ field }) => (
        <Choice label={t('agenda.status')} options={STATUSES} value={field.value} onChange={(v) => v && field.onChange(v)} labelFor={(s) => t(`projectStatus.${s}`)} />
      )} />
      <Controller control={control} name="priority" render={({ field }) => (
        <Choice label={t('followUps.priority')} options={PRIORITIES} value={field.value} onChange={(v) => v && field.onChange(v)} labelFor={(p) => t(`priority.${p}`)} />
      )} />
      <FormField control={control} name="businessImpact" label={t('agenda.impact')} multiline />
      <FormField control={control} name="nextAction" label={t('agenda.nextAction')} />
      <DateField control={control} name="relevantDate" label={t('agenda.relevantDate')} quick={false} />
      <DateField control={control} name="targetDate" label={t('agenda.targetDate')} />
      <FormField control={control} name="projectReference" label={t('observations.project')} hint={t('common.optional')} />
      <Controller control={control} name="includeInReport" render={({ field }) => (
        <Toggle label={t('agenda.includeInReport')} value={field.value} onChange={field.onChange} />
      )} />
      <InlineError error={save.error ?? remove.error} />
      <Button label={t('common.save')} loading={save.isPending} onPress={handleSubmit((v) => save.mutate(v))} />
      {id ? <Button variant="danger" label={t('common.delete')} onPress={() => Alert.alert(t('common.delete'), undefined, [
        { text: t('common.cancel'), style: 'cancel' },
        { text: t('common.delete'), style: 'destructive', onPress: () => remove.mutate() },
      ])} /> : null}
    </Screen>
  );
}
