import { router } from 'expo-router';
import { View } from 'react-native';
import { useTranslation } from 'react-i18next';

import type { FollowUp, Observation } from '../api/types';
import { formatDate } from '../utils/date';
import { Body, Card, Chip, Row, Wrap } from './ui';

export function FollowUpRow({ item }: { item: FollowUp }) {
  const { t, i18n } = useTranslation();
  return (
    <Card onPress={() => router.push({ pathname: '/follow-up/[id]', params: { id: item.id } })} testID={`follow-up-${item.id}`}>
      <Body style={{ fontWeight: '600' }}>{item.title}</Body>
      <Wrap>
        {item.priority !== 'NORMAL' ? <Chip label={t(`priority.${item.priority}`)} tone={item.priority === 'CRITICAL' ? 'danger' : 'warning'} /> : null}
        {item.overdue ? <Chip label={t('followUps.overdue')} tone="danger" /> : null}
        {item.status === 'WAITING_FOR_RESPONSE' ? <Chip label={t('status.WAITING_FOR_RESPONSE')} tone="info" /> : null}
        {item.deadlineChanged ? <Chip label={t('followUps.deadlineChanged')} /> : null}
      </Wrap>
      <Row>
        <Body muted>{item.dueDate ? formatDate(item.dueDate, i18n.language) : t('followUps.noDueDate')}</Body>
        {item.teamMemberName ? <Body muted>· {item.teamMemberName}</Body> : null}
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
