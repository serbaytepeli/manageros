import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { followUpApi } from '../api/endpoints';
import { keys } from '../api/queries';
import type { UUID } from '../api/types';
import { FollowUpRow } from '../components/rows';
import { Body, Button, Card, InlineError, SectionTitle } from '../components/ui';
import { spacing, usePalette } from '../theme';
import { today as todayIn } from '../utils/date';

function Count({ label, value, testID, danger }: { label: string; value: number | undefined; testID: string; danger?: boolean }) {
  const p = usePalette();
  return (
    // Equal columns that wrap their label instead of clipping it on narrow screens or large text sizes.
    <Card style={{ flex: 1, minWidth: 0, alignItems: 'center', gap: spacing.xs }} testID={testID}>
      <Body style={{ fontSize: 22, fontWeight: '700', ...(danger && value ? { color: p.danger } : null) }} testID={`${testID}-value`}>{value ?? '–'}</Body>
      <Body muted style={{ textAlign: 'center' }}>{label}</Body>
    </Card>
  );
}

/**
 * A member's tasks (follow-ups assigned to them): open / overdue / completed counts, the open list with due dates
 * and critical marks, and the completed list on demand. Rows open the existing task detail, where completing,
 * rescheduling and editing already live. Uses the same follow-up search as the follow-up tab, so every list
 * refreshes together after a save (`invalidateRecords`).
 */
export function MemberTasks({ memberId }: { memberId: UUID }) {
  const { t } = useTranslation();
  const [showCompleted, setShowCompleted] = useState(false);
  const today = todayIn();
  const open = useQuery({
    queryKey: keys.followUps(`member:${memberId}:OPEN`),
    queryFn: () => followUpApi.search({ view: 'OPEN', teamMemberId: memberId, size: 200 }),
  });
  const overdue = useQuery({
    queryKey: keys.followUps(`member:${memberId}:OVERDUE`),
    queryFn: () => followUpApi.search({ view: 'OVERDUE', teamMemberId: memberId, size: 1 }),
  });
  // Cancelled tasks are not "completed".
  const completed = useQuery({
    queryKey: keys.followUps(`member:${memberId}:COMPLETED:${showCompleted}`),
    queryFn: () => followUpApi.search({ view: 'COMPLETED', status: 'COMPLETED', teamMemberId: memberId, size: showCompleted ? 50 : 1 }),
  });
  const completedCount = completed.data?.totalItems;

  return (
    <View style={{ gap: spacing.sm }} testID="member-tasks">
      <SectionTitle>{t('team.tasks')}</SectionTitle>
      <View style={{ flexDirection: 'row', gap: spacing.sm }}>
        <Count label={t('team.openTasks')} value={open.data?.totalItems} testID="member-tasks-open" />
        <Count label={t('team.overdueTasks')} value={overdue.data?.totalItems} testID="member-tasks-overdue" danger />
        <Count label={t('team.completedTasks')} value={completedCount} testID="member-tasks-completed" />
      </View>
      <InlineError error={open.error ?? overdue.error ?? completed.error} />
      {open.data?.items.length === 0 ? <Body muted testID="member-tasks-empty">{t('team.noOpenTasks')}</Body> : null}
      {open.data?.items.map((f) => <FollowUpRow key={f.id} item={f} today={today} showMember={false} />)}
      {completedCount ? (
        <Button compact variant="ghost" testID="member-tasks-toggle-completed"
          label={showCompleted ? t('team.hideCompleted') : t('team.showCompleted', { count: completedCount })}
          onPress={() => setShowCompleted(!showCompleted)} />
      ) : null}
      {showCompleted ? completed.data?.items.map((f) => <FollowUpRow key={f.id} item={f} showMember={false} />) : null}
    </View>
  );
}
