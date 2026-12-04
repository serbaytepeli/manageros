import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { observationApi } from '../../../api/endpoints';
import { keys } from '../../../api/queries';
import type { Sentiment } from '../../../api/types';
import { ObservationRow } from '../../../components/rows';
import { Button, Chip, Empty, ErrorView, Field, Loading, Screen, Wrap } from '../../../components/ui';

const SENTIMENTS: Sentiment[] = ['POSITIVE', 'NEUTRAL', 'NEGATIVE'];

export default function ObservationsScreen() {
  const { t } = useTranslation();
  const [sentiment, setSentiment] = useState<Sentiment | undefined>();
  const [q, setQ] = useState('');
  const filter = { sentiment, q: q.trim() || undefined, size: 50 };
  const list = useQuery({ queryKey: keys.observations(filter), queryFn: () => observationApi.search(filter) });

  return (
    <Screen refreshing={list.isFetching} onRefresh={() => void list.refetch()}>
      <Button label={t('observations.add')} onPress={() => router.push('/observations/edit')} />
      <Field label={t('common.search')} value={q} onChangeText={setQ} />
      <Wrap>
        <Chip label={t('common.all')} selected={!sentiment} onPress={() => setSentiment(undefined)} />
        {SENTIMENTS.map((s) => <Chip key={s} label={t(`sentiment.${s}`)} selected={sentiment === s} onPress={() => setSentiment(s)} />)}
      </Wrap>
      {list.isPending ? <Loading /> : list.isError ? <ErrorView error={list.error} onRetry={() => void list.refetch()} /> : null}
      {list.data?.items.length === 0 ? <Empty /> : null}
      {list.data?.items.map((o) => <ObservationRow key={o.id} item={o} />)}
    </Screen>
  );
}
