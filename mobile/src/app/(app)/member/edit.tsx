import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useEffect } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { useTranslation } from 'react-i18next';
import { z } from 'zod';

import { teamApi } from '../../../api/endpoints';
import { invalidateRecords, keys } from '../../../api/queries';
import type { Role, Seniority } from '../../../api/types';
import { blankToNull, DateField, FormField } from '../../../components/form';
import { Button, Choice, InlineError, Loading, Screen } from '../../../components/ui';
import { optionalDate, optionalText, requiredText } from '../../../utils/validation';

const ROLES: Role[] = ['SOFTWARE_DEVELOPER', 'BUSINESS_ANALYST'];
const SENIORITIES: Seniority[] = ['JUNIOR', 'MID', 'SENIOR', 'LEAD'];

const schema = z.object({
  firstName: requiredText(80),
  lastName: requiredText(80),
  displayName: optionalText(80),
  role: z.enum(['SOFTWARE_DEVELOPER', 'BUSINESS_ANALYST']),
  seniority: z.enum(['JUNIOR', 'MID', 'SENIOR', 'LEAD']).nullable().optional(),
  customTitle: optionalText(120),
  joinedOn: optionalDate,
  profileNotes: optionalText(4000),
});
type Values = z.infer<typeof schema>;

export default function MemberEditScreen() {
  const { id } = useLocalSearchParams<{ id?: string }>();
  const { t } = useTranslation();
  const existing = useQuery({ queryKey: keys.member(id ?? ''), queryFn: () => teamApi.get(id!), enabled: !!id });
  const { control, handleSubmit, reset } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: { firstName: '', lastName: '', displayName: '', role: 'SOFTWARE_DEVELOPER', seniority: null, customTitle: '', joinedOn: '', profileNotes: '' },
  });

  useEffect(() => {
    const m = existing.data?.member;
    if (m) {
      reset({
        firstName: m.firstName, lastName: m.lastName, displayName: m.displayName ?? '', role: m.role, seniority: m.seniority,
        customTitle: m.customTitle ?? '', joinedOn: m.joinedOn ?? '', profileNotes: m.profileNotes ?? '',
      });
    }
  }, [existing.data, reset]);

  const save = useMutation({
    mutationFn: (v: Values) => {
      const body = { ...blankToNull(v), role: v.role, version: existing.data?.member.version ?? null };
      return id ? teamApi.update(id, body) : teamApi.create(body);
    },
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
      <FormField control={control} name="firstName" label={t('team.firstName')} testID="member-first-name" />
      <FormField control={control} name="lastName" label={t('team.lastName')} testID="member-last-name" />
      <FormField control={control} name="displayName" label={t('team.displayName')} hint={t('common.optional')} />
      <Controller control={control} name="role" render={({ field }) => (
        <Choice label={t('team.role')} options={ROLES} value={field.value} onChange={(v) => v && field.onChange(v)} labelFor={(r) => t(`roles.${r}`)} />
      )} />
      <Controller control={control} name="seniority" render={({ field }) => (
        <Choice label={t('team.seniority')} options={SENIORITIES} value={field.value} onChange={field.onChange} labelFor={(s) => t(`seniority.${s}`)} allowEmpty />
      )} />
      <FormField control={control} name="customTitle" label={t('team.customTitle')} hint={t('common.optional')} />
      <DateField control={control} name="joinedOn" label={t('team.joinedOn')} quick={false} />
      <FormField control={control} name="profileNotes" label={t('team.profileNotes')} multiline />
      <InlineError error={save.error} />
      <Button label={t('common.save')} loading={save.isPending} onPress={handleSubmit((v) => save.mutate(v))} testID="member-save" />
    </Screen>
  );
}
