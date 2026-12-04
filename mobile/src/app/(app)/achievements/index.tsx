import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { achievementApi } from '../../../api/endpoints';
import { keys } from '../../../api/queries';
import { Body, Button, Card, Chip, Empty, ErrorView, Loading, Screen, Wrap } from '../../../components/ui';
import { formatDate } from '../../../utils/date';

export default function AchievementsScreen() {
  const { t, i18n } = useTranslation();
  const list = useQuery({ queryKey: keys.achievements, queryFn: achievementApi.list });
  return (
    <Screen refreshing={list.isFetching} onRefresh={() => void list.refetch()}>
      <Button label={t('achievements.add')} onPress={() => router.push('/achievements/edit')} />
      {list.isPending ? <Loading /> : list.isError ? <ErrorView error={list.error} onRetry={() => void list.refetch()} /> : null}
      {list.data?.length === 0 ? <Empty /> : null}
      {list.data?.map((a) => (
        <Card key={a.id} onPress={() => router.push({ pathname: '/achievements/edit', params: { id: a.id } })}>
          <Body style={{ fontWeight: '600' }}>{a.title}</Body>
          <Body muted>{formatDate(a.achievedOn, i18n.language)}</Body>
          <Wrap>{a.impactCategories.map((c) => <Chip key={c} label={t(`impact.${c}`)} />)}</Wrap>
          {a.missingInformation.length > 0 ? <Body muted>{`${t('achievements.missingInfo')}: ${a.missingInformation.length}`}</Body> : null}
        </Card>
      ))}
    </Screen>
  );
}
