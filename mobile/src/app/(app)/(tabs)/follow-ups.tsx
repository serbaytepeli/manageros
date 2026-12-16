import { useQuery } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { ScrollView } from 'react-native';
import { useTranslation } from 'react-i18next';

import { followUpApi } from '../../../api/endpoints';
import { keys } from '../../../api/queries';
import type { FollowUpView } from '../../../api/types';
import { FollowUpRow } from '../../../components/rows';
import { Body, Button, Chip, Empty, ErrorView, Loading, Row, Screen } from '../../../components/ui';
import { spacing } from '../../../theme';
import { today } from '../../../utils/date';

const VIEWS: FollowUpView[] = ['OPEN', 'TODAY', 'OVERDUE', 'UPCOMING', 'CRITICAL', 'WAITING', 'COMPLETED', 'ALL'];
const DEFAULT_VIEW: FollowUpView = 'OPEN';

function asView(value: string | undefined): FollowUpView | null {
  return value && (VIEWS as string[]).includes(value) ? (value as FollowUpView) : null;
}

export default function FollowUpsScreen() {
  const { t } = useTranslation();
  const params = useLocalSearchParams<{ view?: string }>();
  const [view, setView] = useState<FollowUpView>(asView(params.view) ?? DEFAULT_VIEW);
  // A dashboard card opens this tab with ?view=OVERDUE etc.; the filter follows the latest card tapped.
  const [lastParam, setLastParam] = useState(params.view);
  if (params.view !== lastParam) {
    setLastParam(params.view);
    const requested = asView(params.view);
    if (requested) {
      setView(requested);
    }
  }
  const list = useQuery({ queryKey: keys.followUps(view), queryFn: () => followUpApi.search({ view, size: 100 }) });

  const clearFilter = () => {
    setView(DEFAULT_VIEW);
    router.setParams({ view: undefined });
  };

  return (
    <Screen refreshing={list.isFetching && !list.isPending} onRefresh={() => void list.refetch()} testID="follow-ups">
      <Button label={t('followUps.add')} onPress={() => router.push('/follow-up/edit')} testID="follow-up-add" />
      <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: spacing.sm }}>
        {VIEWS.map((v) => <Chip key={v} label={t(`followUps.views.${v}`)} selected={view === v} onPress={() => setView(v)} testID={`view-${v}`} />)}
      </ScrollView>
      {view !== DEFAULT_VIEW ? (
        <Row>
          <Body muted style={{ flex: 1 }} testID="follow-up-filter">
            {/* The count comes from the same filtered list shown below, never from a stale or loading state. */}
            {list.data
              ? t('followUps.filteredBy', { view: t(`followUps.views.${view}`), count: list.data.totalItems })
              : t(`followUps.views.${view}`)}
          </Body>
          <Chip label={`✕ ${t('followUps.clearFilter')}`} onPress={clearFilter} testID="follow-up-clear-filter" />
        </Row>
      ) : null}
      {list.isPending ? <Loading /> : list.isError ? <ErrorView error={list.error} onRetry={() => void list.refetch()} /> : null}
      {list.data?.items.length === 0 ? <Empty /> : null}
      {list.data?.items.map((f) => <FollowUpRow key={f.id} item={f} today={view === 'COMPLETED' ? undefined : today()} />)}
    </Screen>
  );
}
