import { useMutation, useQuery } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { achievementApi, reportApi, strategyApi } from '../../../api/endpoints';
import { invalidateRecords, keys, useActiveTeam } from '../../../api/queries';
import { REPORT_TONES, ReportType } from '../../../api/types';
import { MemberPicker } from '../../../components/form';
import { Body, Button, Choice, Field, InlineError, Notice, Screen } from '../../../components/ui';
import { defaultPeriod, needsMember, ReportFormState, toGenerateRequest, validateReportForm, variantsFor } from '../../../reports/reportForm';
import { isValidISODate, today } from '../../../utils/date';

const TYPES: ReportType[] = [
  'ONE_TO_ONE_PREP', 'DEVELOPMENT_CONVERSATION', 'CRITICAL_FEEDBACK', 'OBSERVATION_SUMMARY', 'MID_YEAR_REVIEW', 'ANNUAL_REVIEW',
  'WEEKLY_EXECUTIVE', 'ACHIEVEMENT_NARRATIVE', 'SELF_PERFORMANCE', 'STRATEGY_ANALYSIS',
];

export default function NewReportScreen() {
  const params = useLocalSearchParams<{ type?: ReportType; memberId?: string; strategicIdeaId?: string; achievementId?: string; start?: string; end?: string }>();
  const { t, i18n } = useTranslation();
  const initialType: ReportType = params.type && TYPES.includes(params.type) ? params.type : 'ONE_TO_ONE_PREP';
  const initialPeriod = defaultPeriod(initialType, today());
  const [form, setForm] = useState<ReportFormState>({
    reportType: initialType,
    teamMemberId: params.memberId ?? null,
    strategicIdeaId: params.strategicIdeaId ?? null,
    achievementId: params.achievementId ?? null,
    periodStart: params.start ?? initialPeriod.start,
    periodEnd: params.end ?? initialPeriod.end,
    tone: 'BALANCED_CONSTRUCTIVE',
    variant: variantsFor(initialType)[0] ?? null,
    instructions: '',
  });
  const team = useActiveTeam();
  const ideas = useQuery({ queryKey: keys.ideas, queryFn: () => strategyApi.list(), enabled: form.reportType === 'STRATEGY_ANALYSIS' });
  const achievements = useQuery({ queryKey: keys.achievements, queryFn: achievementApi.list, enabled: form.reportType === 'ACHIEVEMENT_NARRATIVE' });

  const set = (patch: Partial<ReportFormState>) => setForm((f) => ({ ...f, ...patch }));
  const changeType = (type: ReportType) => {
    const period = defaultPeriod(type, today());
    set({ reportType: type, periodStart: period.start, periodEnd: period.end, variant: variantsFor(type)[0] ?? null });
  };

  const issues = validateReportForm(form);
  const datesValid = isValidISODate(form.periodStart) && isValidISODate(form.periodEnd);
  const generate = useMutation({
    mutationFn: () => reportApi.generate(toGenerateRequest(form, i18n.language === 'en' ? 'en' : 'tr')),
    onSuccess: async (r) => {
      await invalidateRecords();
      router.replace({ pathname: '/reports/[id]', params: { id: r.summary.id } });
    },
  });

  const variants = variantsFor(form.reportType);
  const usesPeriod = form.reportType !== 'STRATEGY_ANALYSIS' && form.reportType !== 'ACHIEVEMENT_NARRATIVE';

  return (
    <Screen>
      <Choice label={t('reports.type')} options={TYPES} value={form.reportType} onChange={(v) => v && changeType(v)} labelFor={(x) => t(`reportType.${x}`)} />
      {needsMember(form.reportType) ? (
        <MemberPicker label={t('reports.member')} members={team.data ?? []} value={form.teamMemberId} onChange={(v) => set({ teamMemberId: v })} />
      ) : null}
      {form.reportType === 'STRATEGY_ANALYSIS' ? (
        <Choice label={t('reports.strategicIdea')} options={(ideas.data ?? []).map((i) => i.id)} value={form.strategicIdeaId}
          onChange={(v) => set({ strategicIdeaId: v })} labelFor={(id) => ideas.data?.find((i) => i.id === id)?.title ?? t('common.none')} />
      ) : null}
      {form.reportType === 'ACHIEVEMENT_NARRATIVE' ? (
        <Choice label={t('reports.achievement')} options={(achievements.data ?? []).map((a) => a.id)} value={form.achievementId}
          onChange={(v) => set({ achievementId: v })} labelFor={(id) => achievements.data?.find((a) => a.id === id)?.title ?? t('common.none')} />
      ) : null}
      {usesPeriod ? (
        <>
          <Field label={t('reports.periodStart')} value={form.periodStart} onChangeText={(v) => set({ periodStart: v })} autoCapitalize="none" />
          <Field label={t('reports.periodEnd')} value={form.periodEnd} onChangeText={(v) => set({ periodEnd: v })} autoCapitalize="none" />
        </>
      ) : null}
      {needsMember(form.reportType) ? (
        <Choice label={t('reports.tone')} options={REPORT_TONES} value={form.tone} onChange={(v) => set({ tone: v })} labelFor={(x) => t(`tone.${x}`)} />
      ) : null}
      {variants.length > 0 ? (
        <Choice label={t('reports.variant')} options={variants} value={form.variant} onChange={(v) => set({ variant: v })} labelFor={(x) => t(`variant.${x}`)} />
      ) : null}
      <Field label={t('reports.instructions')} value={form.instructions} onChangeText={(v) => set({ instructions: v })} multiline maxLength={2000} />
      <Notice>{t('reports.reviewBeforeSharing')}</Notice>
      {generate.isPending ? <Body muted>{t('reports.generating')}</Body> : null}
      <InlineError error={generate.error} />
      <Button label={t('reports.generate')} loading={generate.isPending} disabled={issues.length > 0 || (usesPeriod && !datesValid)}
        onPress={() => generate.mutate()} testID="report-generate" />
    </Screen>
  );
}
