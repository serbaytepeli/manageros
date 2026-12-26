import { useMutation, useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { agendaApi } from '../../../api/endpoints';
import { invalidateRecords, keys, useCategories } from '../../../api/queries';
import { Body, Button, Card, Chip, Empty, ErrorView, InlineError, Loading, Row, Screen, SectionTitle, Wrap } from '../../../components/ui';
import { addDays, formatDate, today, weekRange } from '../../../utils/date';
import { agendaCategoryLabel } from '../../../i18n/labels';

export default function AgendaScreen() {
  const { t, i18n } = useTranslation();
  const [anchor, setAnchor] = useState(today());
  const { start, end } = weekRange(anchor);
  const categories = useCategories();
  const items = useQuery({ queryKey: keys.agenda(start, end), queryFn: () => agendaApi.items(start, end) });
  const candidates = useQuery({ queryKey: ['carryCandidates', start], queryFn: () => agendaApi.carryForwardCandidates(start) });
  const carry = useMutation({
    mutationFn: () => agendaApi.carryForward((candidates.data ?? []).map((c) => c.id), start),
    onSuccess: async () => {
      await invalidateRecords();
    },
  });

  if (items.isPending || categories.isPending) {
    return <Loading />;
  }
  if (items.isError) {
    return <ErrorView error={items.error} onRetry={() => void items.refetch()} />;
  }

  const grouped = (categories.data ?? []).filter((c) => c.enabled)
    .map((c) => ({ category: c, entries: items.data.filter((i) => i.categoryId === c.id) }))
    .filter((g) => g.entries.length > 0);

  return (
    <Screen refreshing={items.isFetching} onRefresh={() => { void items.refetch(); void candidates.refetch(); }}>
      <Row style={{ justifyContent: 'space-between' }}>
        <Button compact variant="secondary" label="‹" onPress={() => setAnchor(addDays(start, -7))} />
        <Body style={{ fontWeight: '600' }}>{t('agenda.weekOf', { start: formatDate(start, i18n.language), end: formatDate(end, i18n.language) })}</Body>
        <Button compact variant="secondary" label="›" onPress={() => setAnchor(addDays(start, 7))} />
      </Row>
      <Wrap>
        <Button compact label={t('agenda.add')} onPress={() => router.push({ pathname: '/agenda/edit', params: { date: start > today() ? start : today() < end ? today() : end } })} />
        <Button compact variant="secondary" label={t('agenda.generateReport')}
          onPress={() => router.push({ pathname: '/reports/new', params: { type: 'WEEKLY_EXECUTIVE', start, end } })} />
      </Wrap>
      {(candidates.data?.length ?? 0) > 0 ? (
        <Card>
          <Body>{t('agenda.carryForwardHint')}</Body>
          {candidates.data!.map((c) => <Body key={c.id} muted>• {c.title}</Body>)}
          <Button compact variant="secondary" label={`${t('agenda.carryForward')} (${candidates.data!.length})`} loading={carry.isPending} onPress={() => carry.mutate()} />
          <InlineError error={carry.error} />
        </Card>
      ) : null}
      {grouped.length === 0 ? <Empty text={t('agenda.noItems')} /> : null}
      {grouped.map((g) => (
        <Card key={g.category.id}>
          <SectionTitle>{agendaCategoryLabel(g.category, t)}</SectionTitle>
          {g.entries.map((i) => (
            <Card key={i.id} onPress={() => router.push({ pathname: '/agenda/edit', params: { id: i.id } })}>
              <Body style={{ fontWeight: '600' }}>{i.title}</Body>
              <Wrap>
                {i.status ? <Chip label={t(`projectStatus.${i.status}`)} tone={i.status === 'AT_RISK' || i.status === 'DELAYED' ? 'warning' : i.status === 'COMPLETED' ? 'success' : undefined} /> : null}
                {i.priority && i.priority !== 'NORMAL' ? <Chip label={t(`priority.${i.priority}`)} tone="danger" /> : null}
                {i.stale ? <Chip label={t('agenda.stale')} tone="warning" /> : null}
              </Wrap>
              {i.nextAction ? <Body muted>{`${t('agenda.nextAction')}: ${i.nextAction}`}</Body> : null}
            </Card>
          ))}
        </Card>
      ))}
    </Screen>
  );
}
