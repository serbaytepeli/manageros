import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { reportApi } from '../../../api/endpoints';
import { keys } from '../../../api/queries';
import { Body, Button, Card, Chip, Empty, ErrorView, Loading, Screen, Wrap } from '../../../components/ui';
import { formatDate } from '../../../utils/date';

export default function ReportsScreen() {
  const { t, i18n } = useTranslation();
  const list = useQuery({ queryKey: keys.reports({}), queryFn: () => reportApi.list() });
  return (
    <Screen refreshing={list.isFetching} onRefresh={() => void list.refetch()}>
      <Button label={t('reports.generate')} onPress={() => router.push('/reports/new')} testID="reports-new" />
      {list.isPending ? <Loading /> : list.isError ? <ErrorView error={list.error} onRetry={() => void list.refetch()} /> : null}
      {list.data?.length === 0 ? <Empty text={t('reports.noReports')} /> : null}
      {list.data?.map((r) => (
        <Card key={r.id} onPress={() => router.push({ pathname: '/reports/[id]', params: { id: r.id } })}>
          <Body style={{ fontWeight: '600' }}>{r.title}</Body>
          <Wrap>
            <Chip label={t(`reportType.${r.reportType}`)} />
            <Chip label={t(`reportStatus.${r.status}`)} tone={r.status === 'REVIEWED' ? 'success' : undefined} />
            {r.teamMemberName ? <Chip label={r.teamMemberName} /> : null}
          </Wrap>
          <Body muted>{formatDate(r.createdAt, i18n.language)}</Body>
        </Card>
      ))}
    </Screen>
  );
}
