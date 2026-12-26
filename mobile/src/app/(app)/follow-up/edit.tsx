import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useEffect } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { useTranslation } from 'react-i18next';
import { z } from 'zod';

import { followUpApi } from '../../../api/endpoints';
import { invalidateRecords, keys, useActiveTeam } from '../../../api/queries';
import type { Priority, Recurrence } from '../../../api/types';
import { blankToNull, DateField, FormField, MemberPicker } from '../../../components/form';
import { Button, Choice, InlineError, Loading, Screen, Toggle } from '../../../components/ui';
import { useIdempotencyKey } from '../../../utils/useIdempotencyKey';
import { optionalDate, optionalText, requiredText } from '../../../utils/validation';

const PRIORITIES: Priority[] = ['NORMAL', 'HIGH', 'CRITICAL'];
const RECURRENCES: Recurrence[] = ['NONE', 'DAILY', 'WEEKDAYS', 'WEEKLY'];

const schema = z.object({
  title: requiredText(200),
  description: optionalText(4000),
  teamMemberId: z.string().nullable(),
  projectReference: optionalText(120),
  priority: z.enum(['NORMAL', 'HIGH', 'CRITICAL']),
  dueDate: optionalDate,
  recurrence: z.enum(['NONE', 'DAILY', 'WEEKDAYS', 'WEEKLY']),
  remindUntilCompleted: z.boolean(),
});
type Values = z.infer<typeof schema>;

export default function FollowUpEditScreen() {
  const { id, teamMemberId } = useLocalSearchParams<{ id?: string; teamMemberId?: string }>();
  const { t } = useTranslation();
  const idempotencyKey = useIdempotencyKey();
  const team = useActiveTeam();
  const existing = useQuery({ queryKey: keys.followUp(id ?? ''), queryFn: () => followUpApi.get(id!), enabled: !!id });
  const { control, handleSubmit, reset } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: { title: '', description: '', teamMemberId: teamMemberId || null, projectReference: '', priority: 'NORMAL', dueDate: '', recurrence: 'NONE', remindUntilCompleted: false },
  });

  useEffect(() => {
    const f = existing.data?.followUp;
    if (f) {
      reset({
        title: f.title, description: f.description ?? '', teamMemberId: f.teamMemberId, projectReference: f.projectReference ?? '',
        priority: f.priority, dueDate: f.dueDate ?? '', recurrence: f.recurrence, remindUntilCompleted: f.remindUntilCompleted,
      });
    }
  }, [existing.data, reset]);

  const save = useMutation({
    mutationFn: (v: Values) => {
      const f = existing.data?.followUp;
      const body = {
        ...blankToNull(v), priority: v.priority, recurrence: v.recurrence, remindUntilCompleted: v.remindUntilCompleted,
        observationId: f?.observationId ?? null, strategicIdeaId: f?.strategicIdeaId ?? null, reminderAt: f?.reminderAt ?? null,
        version: f?.version ?? null,
      };
      return id ? followUpApi.update(id, body) : followUpApi.create(body, idempotencyKey);
    },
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
      <FormField control={control} name="title" label={t('followUps.titleField')} testID="follow-up-title" />
      <FormField control={control} name="description" label={t('followUps.description')} multiline />
      <Controller control={control} name="teamMemberId" render={({ field }) => (
        <MemberPicker label={t('followUps.member')} members={team.data ?? []} value={field.value} onChange={field.onChange} allowEmpty />
      )} />
      <Controller control={control} name="priority" render={({ field }) => (
        <Choice label={t('followUps.priority')} options={PRIORITIES} value={field.value} onChange={(v) => v && field.onChange(v)} labelFor={(p) => t(`priority.${p}`)} />
      )} />
      <DateField control={control} name="dueDate" label={t('followUps.dueDate')} />
      <Controller control={control} name="recurrence" render={({ field }) => (
        <Choice label={t('followUps.recurrence')} options={RECURRENCES} value={field.value} onChange={(v) => v && field.onChange(v)} labelFor={(r) => t(`recurrence.${r}`)} />
      )} />
      <Controller control={control} name="remindUntilCompleted" render={({ field }) => (
        <Toggle label={t('followUps.remindUntilCompleted')} value={field.value} onChange={field.onChange} />
      )} />
      <FormField control={control} name="projectReference" label={t('observations.project')} hint={t('common.optional')} />
      <InlineError error={save.error} />
      <Button label={t('common.save')} loading={save.isPending} onPress={handleSubmit((v) => save.mutate(v))} testID="follow-up-save" />
    </Screen>
  );
}
