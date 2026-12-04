import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { dashboardApi } from '../../../api/endpoints';
import { keys } from '../../../api/queries';
import { FollowUpRow, ObservationRow } from '../../../components/rows';
import { Body, Button, Card, ErrorView, Loading, Notice, Row, Screen, SectionTitle, Title } from '../../../components/ui';
import { useSession } from '../../../stores/session';
import { spacing, usePalette } from '../../../theme';
import { formatDate } from '../../../utils/date';

function Stat({ label, value, tone }: { label: string; value: number; tone?: 'danger' | 'warning' }) {
  const p = usePalette();
  return (
    <Card style={{ flex: 1, minWidth: 96, padding: spacing.md }}>
      <Body style={{ fontSize: 24, fontWeight: '700', color: tone && value > 0 ? p[tone] : p.text }}>{String(value)}</Body>
      <Body muted>{label}</Body>
    </Card>
  );
}

export default function TodayScreen() {
  const { t, i18n } = useTranslation();
  const user = useSession((s) => s.user);
  const dashboard = useQuery({ queryKey: keys.dashboard, queryFn: dashboardApi.get });
  const briefing = useQuery({ queryKey: keys.briefing, queryFn: dashboardApi.briefing });

  if (dashboard.isPending || briefing.isPending) {
    return <Loading />;
  }
  if (dashboard.isError || briefing.isError) {
    return <ErrorView error={dashboard.error ?? briefing.error} onRetry={() => { void dashboard.refetch(); void briefing.refetch(); }} />;
  }
  const d = dashboard.data;
  const b = briefing.data;
  const c = d.followUpCounts;
  const nothingUrgent = b.today.length + b.overdue.length + b.critical.length === 0;

  return (
    <Screen refreshing={dashboard.isFetching} onRefresh={() => { void dashboard.refetch(); void briefing.refetch(); }}>
      <Title>{t('dashboard.greeting', { name: user?.displayName?.split(' ')[0] ?? '' })}</Title>
      <Body muted>{formatDate(d.today, i18n.language)}</Body>

      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: spacing.sm }}>
        <Stat label={t('dashboard.todayFollowUps')} value={c.today} />
        <Stat label={t('dashboard.overdue')} value={c.overdue} tone="danger" />
        <Stat label={t('dashboard.critical')} value={c.critical} tone="warning" />
        <Stat label={t('dashboard.waiting')} value={c.waiting} />
      </View>

      {b.weeklyReportReminder.due ? (
        <Card>
          <Body>{t('dashboard.weeklyReportDue', { start: formatDate(b.weeklyReportReminder.weekStart, i18n.language), end: formatDate(b.weeklyReportReminder.weekEnd, i18n.language) })}</Body>
          <Button label={t('dashboard.createWeekly')} compact onPress={() => router.push({ pathname: '/reports/new', params: { type: 'WEEKLY_EXECUTIVE' } })} />
        </Card>
      ) : null}

      <SectionTitle>{t('dashboard.briefing')}</SectionTitle>
      {nothingUrgent ? <Notice tone="success">{t('dashboard.allClear')}</Notice> : null}
      {b.overdue.map((f) => <FollowUpRow key={`o-${f.id}`} item={f} />)}
      {b.today.filter((f) => !b.overdue.some((o) => o.id === f.id)).map((f) => <FollowUpRow key={`t-${f.id}`} item={f} />)}
      {b.critical.filter((f) => !f.overdue && !b.today.some((x) => x.id === f.id)).map((f) => <FollowUpRow key={`c-${f.id}`} item={f} />)}

      {b.pendingResponses.length > 0 ? <SectionTitle>{t('dashboard.waiting')}</SectionTitle> : null}
      {b.pendingResponses.map((f) => <FollowUpRow key={`w-${f.id}`} item={f} />)}

      {b.upcomingDeadlines.length > 0 ? <SectionTitle>{t('dashboard.upcomingDeadlines')}</SectionTitle> : null}
      {b.upcomingDeadlines.map((f) => <FollowUpRow key={`u-${f.id}`} item={f} />)}

      {b.limitedObservationCoverage.length > 0 ? (
        <>
          <SectionTitle>{t('dashboard.limitedCoverage')}</SectionTitle>
          <Card>
            {b.limitedObservationCoverage.map((m) => (
              <Row key={m.teamMemberId}>
                <Body style={{ flex: 1 }} >{m.name}</Body>
                <Body muted>{m.daysSince == null ? t('dashboard.neverObserved') : t('dashboard.daysSince', { count: m.daysSince })}</Body>
              </Row>
            ))}
          </Card>
        </>
      ) : null}

      <SectionTitle>{t('dashboard.recentObservations')}</SectionTitle>
      {d.recentObservations.slice(0, 3).map((o) => <ObservationRow key={o.id} item={o} />)}

      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: spacing.sm }}>
        <Stat label={t('dashboard.activeMembers')} value={d.activeTeamMembers} />
        <Stat label={t('dashboard.weeklyAgenda')} value={d.weeklyAgendaItems} />
        <Stat label={t('dashboard.activeIdeas')} value={d.activeStrategicIdeas} />
      </View>
    </Screen>
  );
}
