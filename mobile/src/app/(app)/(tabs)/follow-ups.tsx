import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { ScrollView } from 'react-native';
import { useTranslation } from 'react-i18next';

import { followUpApi } from '../../../api/endpoints';
import { keys } from '../../../api/queries';
import type { FollowUpView } from '../../../api/types';
import { FollowUpRow } from '../../../components/rows';
import { Button, Chip, Empty, ErrorView, Loading, Screen } from '../../../components/ui';
import { spacing } from '../../../theme';

const VIEWS: FollowUpView[] = ['OPEN', 'TODAY', 'OVERDUE', 'UPCOMING', 'CRITICAL', 'WAITING', 'COMPLETED', 'ALL'];

export default function FollowUpsScreen() {
  const { t } = useTranslation();
  const [view, setView] = useState<FollowUpView>('OPEN');
  const list = useQuery({ queryKey: keys.followUps(view), queryFn: () => followUpApi.search({ view, size: 100 }) });

  return (
    <Screen refreshing={list.isFetching} onRefresh={() => void list.refetch()}>
      <Button label={t('followUps.add')} onPress={() => router.push('/follow-up/edit')} testID="follow-up-add" />
      <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: spacing.sm }}>
        {VIEWS.map((v) => <Chip key={v} label={t(`followUps.views.${v}`)} selected={view === v} onPress={() => setView(v)} />)}
      </ScrollView>
      {list.isPending ? <Loading /> : list.isError ? <ErrorView error={list.error} onRetry={() => void list.refetch()} /> : null}
      {list.data?.items.length === 0 ? <Empty /> : null}
      {list.data?.items.map((f) => <FollowUpRow key={f.id} item={f} />)}
    </Screen>
  );
}
