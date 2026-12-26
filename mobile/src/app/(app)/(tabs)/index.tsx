import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { dashboardApi } from '../../../api/endpoints';
import { errorKey } from '../../../api/errors';
import { keys, queryClient } from '../../../api/queries';
import type { FollowUpView } from '../../../api/types';
import { FollowUpRow, ObservationRow } from '../../../components/rows';
import { Body, Button, Card, ErrorView, Loading, Notice, Row, Screen, SectionTitle, Title } from '../../../components/ui';
import { prioritizeBriefing } from '../../../dashboard/briefing';
import { StatGrid } from '../../../dashboard/StatGrid';
import { useSession } from '../../../stores/session';
import { spacing } from '../../../theme';
import { formatDate, formatTime } from '../../../utils/date';

/** The Screen component pads its content by spacing.lg on both sides. */
const SCREEN_INSET = spacing.lg * 2;

/**
 * Opens the follow-up list with the same view the card counts, so the number and the list always agree. `at`
 * makes tapping the same card again re-apply its filter even if the manager changed it in between.
 */
function openFollowUps(view: FollowUpView) {
  router.navigate({ pathname: '/follow-ups', params: { view, at: String(Date.now()) } });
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
      {updatedAt > 0 ? <Body muted testID="dashboard-updated" style={{ fontSize: 12, lineHeight: 17 }}>{t('dashboard.lastUpdated', { time: formatTime(new Date(updatedAt)) })}</Body> : null}
      {refreshError ? (
        <Notice tone="danger">
          {`${t('dashboard.refreshFailed')} ${t(errorKey(refreshError), { defaultValue: t('errors.unknown') })}`}
        </Notice>
      ) : null}

      <StatGrid testID="dashboard-stats" horizontalInset={SCREEN_INSET} items={[
        { key: 'TODAY', label: t('dashboard.todayFollowUps'), value: c.today, onPress: () => openFollowUps('TODAY') },
        { key: 'OVERDUE', label: t('dashboard.overdue'), value: c.overdue, tone: 'danger', onPress: () => openFollowUps('OVERDUE') },
        { key: 'CRITICAL', label: t('dashboard.critical'), value: c.critical, tone: 'warning', onPress: () => openFollowUps('CRITICAL') },
        { key: 'WAITING', label: t('dashboard.waiting'), value: c.waiting, onPress: () => openFollowUps('WAITING') },
      ]} />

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

      <StatGrid horizontalInset={SCREEN_INSET} items={[
        { key: 'MEMBERS', label: t('dashboard.activeMembers'), value: d.activeTeamMembers },
        { key: 'AGENDA', label: t('dashboard.weeklyAgenda'), value: d.weeklyAgendaItems },
        { key: 'IDEAS', label: t('dashboard.activeIdeas'), value: d.activeStrategicIdeas },
      ]} />
    </Screen>
  );
}
