import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { strategyApi } from '../../../api/endpoints';
import { keys } from '../../../api/queries';
import { Body, Button, Card, Chip, Empty, ErrorView, Loading, Screen, Toggle, Wrap } from '../../../components/ui';

export default function StrategyScreen() {
  const { t } = useTranslation();
  const [showArchived, setShowArchived] = useState(false);
  const list = useQuery({ queryKey: [...keys.ideas, showArchived], queryFn: () => strategyApi.list(showArchived) });
  return (
    <Screen refreshing={list.isFetching} onRefresh={() => void list.refetch()}>
      <Button label={t('strategy.add')} onPress={() => router.push('/strategy/edit')} />
      <Toggle label={t('ideaStatus.ARCHIVED')} value={showArchived} onChange={setShowArchived} />
      {list.isPending ? <Loading /> : list.isError ? <ErrorView error={list.error} onRetry={() => void list.refetch()} /> : null}
      {list.data?.length === 0 ? <Empty /> : null}
      {list.data?.map((i) => (
        <Card key={i.id} onPress={() => router.push({ pathname: '/strategy/edit', params: { id: i.id } })}>
          <Body style={{ fontWeight: '600' }}>{i.title}</Body>
          <Body numberOfLines={2} muted>{i.description}</Body>
          <Wrap>
            <Chip label={t(`ideaStatus.${i.status}`)} />
            {i.timeHorizon ? <Chip label={t(`horizon.${i.timeHorizon}`)} /> : null}
            {i.tags.map((tag) => <Chip key={tag} label={`#${tag}`} />)}
          </Wrap>
        </Card>
      ))}
    </Screen>
  );
}
