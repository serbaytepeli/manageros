import { useQuery } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { followUpApi } from '../../../api/endpoints';
import { keys } from '../../../api/queries';
import type { FollowUpView } from '../../../api/types';
import { FollowUpRow } from '../../../components/rows';
import { Body, Button, Chip, Empty, ErrorView, Loading, Screen } from '../../../components/ui';
import { spacing } from '../../../theme';
import { today } from '../../../utils/date';

const VIEWS: FollowUpView[] = ['ALL', 'OPEN', 'TODAY', 'OVERDUE', 'UPCOMING', 'CRITICAL', 'WAITING', 'COMPLETED'];
/** Opening the tab from the tab bar shows everything; "Tümü" also clears any filter. */
const DEFAULT_VIEW: FollowUpView = 'ALL';

function asView(value: string | undefined): FollowUpView | null {
  return value && (VIEWS as string[]).includes(value) ? (value as FollowUpView) : null;
}

export default function FollowUpsScreen() {
  const { t } = useTranslation();
  // `view` comes from a dashboard card (?view=OVERDUE) or the tab bar (?view=ALL); `at` makes a repeated tap
  // count as a new request. The selection is local state otherwise, so coming back from a task detail (which
  // does not change these params) keeps the filter the manager chose.
  const params = useLocalSearchParams<{ view?: string; at?: string }>();
  const [view, setView] = useState<FollowUpView>(asView(params.view) ?? DEFAULT_VIEW);
  const request = `${params.view ?? ''}|${params.at ?? ''}`;
  const [lastRequest, setLastRequest] = useState(request);
  if (request !== lastRequest) {
    setLastRequest(request);
    const requested = asView(params.view);
    if (requested) {
      setView(requested);
    }
  }
  const list = useQuery({ queryKey: keys.followUps(view), queryFn: () => followUpApi.search({ view, size: 100 }) });

  return (
    <Screen refreshing={list.isFetching && !list.isPending} onRefresh={() => void list.refetch()} testID="follow-ups">
      <Button label={t('followUps.add')} onPress={() => router.push('/follow-up/edit')} testID="follow-up-add" />
      {/* Filters wrap onto as many rows as the width and text size need: no horizontal scrolling, no clipping. */}
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: spacing.sm }} testID="follow-up-filters">
        {VIEWS.map((v) => <Chip key={v} label={t(`followUps.views.${v}`)} selected={view === v} onPress={() => setView(v)} testID={`view-${v}`} />)}
      </View>
      {view !== DEFAULT_VIEW ? (
        <Body muted testID="follow-up-filter">
          {/* The count comes from the same filtered list shown below, never from a stale or loading state. */}
          {list.data
            ? t('followUps.filteredBy', { view: t(`followUps.views.${view}`), count: list.data.totalItems })
            : t(`followUps.views.${view}`)}
        </Body>
      ) : null}
      {list.isPending ? <Loading /> : list.isError ? <ErrorView error={list.error} onRetry={() => void list.refetch()} /> : null}
      {list.data?.items.length === 0 ? <Empty /> : null}
      {list.data?.items.map((f) => <FollowUpRow key={f.id} item={f} today={view === 'COMPLETED' ? undefined : today()} />)}
    </Screen>
  );
}
