import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { Pressable, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { dashboardApi } from '../../../api/endpoints';
import { errorKey } from '../../../api/errors';
import { keys, queryClient } from '../../../api/queries';
import type { FollowUpView } from '../../../api/types';
import { FollowUpRow, ObservationRow } from '../../../components/rows';
import { Body, Button, Card, ErrorView, Loading, Notice, Row, Screen, SectionTitle, Title } from '../../../components/ui';
import { prioritizeBriefing } from '../../../dashboard/briefing';
import { useSession } from '../../../stores/session';
import { radius, spacing, usePalette } from '../../../theme';
import { formatDate, formatTime } from '../../../utils/date';

function Stat({ label, value, tone, onPress, testID }: {
  label: string; value: number; tone?: 'danger' | 'warning'; onPress?: () => void; testID?: string;
}) {
  const p = usePalette();
  const content = (
    <>
      <Body style={{ fontSize: 24, fontWeight: '700', color: tone && value > 0 ? p[tone] : p.text }}>{String(value)}</Body>
      <Body muted>{label}</Body>
    </>
  );
  if (!onPress) {
    return <Card style={{ flex: 1, minWidth: 96, padding: spacing.md }}>{content}</Card>;
  }
  return (
    <Pressable
      testID={testID}
      accessibilityRole="button"
      accessibilityLabel={`${label}: ${value}`}
      accessibilityHint={label}
      onPress={onPress}
      style={({ pressed }) => ({
        flex: 1, minWidth: 96, padding: spacing.md, gap: spacing.sm, borderWidth: 1, borderRadius: radius.lg,
        borderColor: p.border, backgroundColor: p.surface, opacity: pressed ? 0.7 : 1,
      })}
    >
      {content}
    </Pressable>
  );
}

/** Opens the follow-up list with the same view the card counts, so the number and the list always agree. */
function openFollowUps(view: FollowUpView) {
  router.navigate({ pathname: '/follow-ups', params: { view } });
}

export default function TodayScreen() {
  const { t, i18n } = useTranslation();
  const user = useSession((s) => s.user);
  const dashboard = useQuery({ queryKey: keys.dashboard, queryFn: dashboardApi.get });
  const briefing = useQuery({ queryKey: keys.briefing, queryFn: dashboardApi.briefing });
  const [refreshing, setRefreshing] = useState(false);
  const [refreshError, setRefreshError] = useState<unknown>(null);

  const refresh = async () => {
    setRefreshing(true);
    setRefreshError(null);
    try {
      const [d, b] = await Promise.all([dashboard.refetch(), briefing.refetch()]);
      if (d.isError || b.isError) {
        setRefreshError(d.error ?? b.error);
      } else {
        // Lists opened from the cards must show the same fresh numbers.
        void queryClient.invalidateQueries({ queryKey: ['followUps'] });
      }
    } finally {
      setRefreshing(false);
    }
  };

  if (!dashboard.data || !briefing.data) {
    if (dashboard.isError || briefing.isError) {
      return <ErrorView error={dashboard.error ?? briefing.error} onRetry={() => void refresh()} />;
    }
    return <Loading />;
  }
  const d = dashboard.data;
  const b = briefing.data;
  const c = d.followUpCounts;
  const actions = prioritizeBriefing(b);
  const updatedAt = Math.max(dashboard.dataUpdatedAt, briefing.dataUpdatedAt);

  return (
    <Screen refreshing={refreshing} onRefresh={() => void refresh()} testID="dashboard">
      <Title>{t('dashboard.greeting', { name: user?.displayName?.split(' ')[0] ?? '' })}</Title>
      <Body muted>{formatDate(d.today, i18n.language)}</Body>
      {updatedAt > 0 ? <Body muted testID="dashboard-updated" style={{ fontSize: 12 }}>{t('dashboard.lastUpdated', { time: formatTime(new Date(updatedAt)) })}</Body> : null}
      {refreshError ? (
        <Notice tone="danger">
          {`${t('dashboard.refreshFailed')} ${t(errorKey(refreshError), { defaultValue: t('errors.unknown') })}`}
        </Notice>
      ) : null}

      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: spacing.sm }}>
        <Stat label={t('dashboard.todayFollowUps')} value={c.today} onPress={() => openFollowUps('TODAY')} testID="stat-TODAY" />
        <Stat label={t('dashboard.overdue')} value={c.overdue} tone="danger" onPress={() => openFollowUps('OVERDUE')} testID="stat-OVERDUE" />
        <Stat label={t('dashboard.critical')} value={c.critical} tone="warning" onPress={() => openFollowUps('CRITICAL')} testID="stat-CRITICAL" />
        <Stat label={t('dashboard.waiting')} value={c.waiting} onPress={() => openFollowUps('WAITING')} testID="stat-WAITING" />
      </View>

      {b.weeklyReportReminder.due ? (
        <Card>
          <Body>{t('dashboard.weeklyReportDue', { start: formatDate(b.weeklyReportReminder.weekStart, i18n.language), end: formatDate(b.weeklyReportReminder.weekEnd, i18n.language) })}</Body>
          <Button label={t('dashboard.createWeekly')} compact onPress={() => router.push({ pathname: '/reports/new', params: { type: 'WEEKLY_EXECUTIVE' } })} />
        </Card>
      ) : null}

      <SectionTitle>{t('dashboard.briefing')}</SectionTitle>
      {actions.length === 0 ? <Notice tone="success">{t('dashboard.allClear')}</Notice> : null}
      {actions.map((f) => <FollowUpRow key={`a-${f.id}`} item={f} today={b.date} />)}

      {b.pendingResponses.length > 0 ? <SectionTitle>{t('dashboard.waiting')}</SectionTitle> : null}
      {b.pendingResponses.map((f) => <FollowUpRow key={`w-${f.id}`} item={f} today={b.date} />)}

      {b.upcomingDeadlines.length > 0 ? <SectionTitle>{t('dashboard.upcomingDeadlines')}</SectionTitle> : null}
      {b.upcomingDeadlines.map((f) => <FollowUpRow key={`u-${f.id}`} item={f} today={b.date} />)}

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
