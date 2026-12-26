import { router } from 'expo-router';
import { View } from 'react-native';
import { useTranslation } from 'react-i18next';

import type { FollowUp, ISODate, Observation } from '../api/types';
import { dueStatus } from '../dashboard/briefing';
import { formatDate } from '../utils/date';
import { Body, Card, Chip, Row, Wrap } from './ui';

/** "3 gündür gecikmiş", "Bugün tamamlanmalı", "Yarın tamamlanmalı", otherwise the date. */
export function useDueLabel() {
  const { t, i18n } = useTranslation();
  return (item: FollowUp, today?: ISODate): string => {
    if (!item.dueDate) {
      return t('followUps.noDueDate');
    }
    const s = today ? dueStatus(item, today) : { kind: 'later' as const };
    switch (s.kind) {
      case 'overdue':
        return t('dashboard.overdueDays', { count: s.days });
      case 'today':
        return t('dashboard.dueToday');
      case 'tomorrow':
        return t('dashboard.dueTomorrow');
      default:
        return formatDate(item.dueDate, i18n.language);
    }
  };
}

export function FollowUpRow({ item, today, showMember = true }: { item: FollowUp; today?: ISODate; showMember?: boolean }) {
  const { t } = useTranslation();
  const dueLabel = useDueLabel();
  const overdue = today ? dueStatus(item, today).kind === 'overdue' : item.overdue;
  return (
    <Card onPress={() => router.push({ pathname: '/follow-up/[id]', params: { id: item.id } })} testID={`follow-up-${item.id}`}>
      <Body style={{ fontWeight: '600' }}>{item.title}</Body>
      <Wrap>
        {item.priority !== 'NORMAL' ? <Chip label={t(`priority.${item.priority}`)} tone={item.priority === 'CRITICAL' ? 'danger' : 'warning'} /> : null}
        {overdue && !today ? <Chip label={t('followUps.overdue')} tone="danger" /> : null}
        {item.status === 'WAITING_FOR_RESPONSE' ? <Chip label={t('status.WAITING_FOR_RESPONSE')} tone="info" /> : null}
        {item.deadlineChanged ? <Chip label={t('followUps.deadlineChanged')} /> : null}
      </Wrap>
      <Row>
        <Body muted style={overdue && today ? { fontWeight: '600' } : undefined} testID={`due-${item.id}`}>{dueLabel(item, today)}</Body>
        {showMember && item.teamMemberName ? <Body muted>· {item.teamMemberName}</Body> : null}
      </Row>
    </Card>
  );
}

export function ObservationRow({ item, showMember = true }: { item: Observation; showMember?: boolean }) {
  const { t, i18n } = useTranslation();
  const tone = item.sentiment === 'POSITIVE' ? 'success' : item.sentiment === 'NEGATIVE' ? 'warning' : 'info';
  return (
    <Card onPress={() => router.push({ pathname: '/observations/edit', params: { id: item.id } })}>
      <Row>
        <Body style={{ fontWeight: '600', flex: 1 }}>{item.title || item.originalText.slice(0, 60)}</Body>
        <Chip label={t(`sentiment.${item.sentiment}`)} tone={tone} />
      </Row>
      <Body numberOfLines={3}>{item.refinedText || item.originalText}</Body>
      <View style={{ flexDirection: 'row', gap: 6 }}>
        <Body muted>{formatDate(item.observedOn, i18n.language)}</Body>
        {showMember ? <Body muted>· {item.teamMemberName}</Body> : null}
      </View>
    </Card>
  );
}
