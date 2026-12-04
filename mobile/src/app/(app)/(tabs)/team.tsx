import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { teamApi } from '../../../api/endpoints';
import { keys } from '../../../api/queries';
import type { MemberStatus } from '../../../api/types';
import { Body, Button, Card, Chip, Empty, ErrorView, Field, Loading, Row, Screen, Wrap } from '../../../components/ui';

export default function TeamScreen() {
  const { t } = useTranslation();
  const [status, setStatus] = useState<MemberStatus>('ACTIVE');
  const [q, setQ] = useState('');
  const team = useQuery({ queryKey: keys.team(status), queryFn: () => teamApi.list({ status }) });

  const filtered = (team.data ?? []).filter((m) =>
    !q.trim() || m.fullName.toLocaleLowerCase('tr').includes(q.trim().toLocaleLowerCase('tr')));

  return (
    <Screen refreshing={team.isFetching} onRefresh={() => void team.refetch()}>
      <Button label={t('team.add')} onPress={() => router.push('/member/edit')} testID="team-add" />
      <Wrap>
        <Chip label={t('team.active')} selected={status === 'ACTIVE'} onPress={() => setStatus('ACTIVE')} />
        <Chip label={t('team.archived')} selected={status === 'ARCHIVED'} onPress={() => setStatus('ARCHIVED')} />
      </Wrap>
      <Field label={t('common.search')} placeholder={t('team.searchPlaceholder')} value={q} onChangeText={setQ} />
      {team.isPending ? <Loading /> : team.isError ? <ErrorView error={team.error} onRetry={() => void team.refetch()} /> : null}
      {team.data && filtered.length === 0 ? <Empty text={t('team.noMembers')} /> : null}
      {filtered.map((m) => (
        <Card key={m.id} onPress={() => router.push({ pathname: '/member/[id]', params: { id: m.id } })} testID={`member-row-${m.id}`}>
          <Row>
            <Body style={{ fontWeight: '600', flex: 1 }}>{m.fullName}</Body>
            {m.seniority ? <Chip label={t(`seniority.${m.seniority}`)} /> : null}
          </Row>
          <Body muted>{m.customTitle || t(`roles.${m.role}`)}</Body>
        </Card>
      ))}
    </Screen>
  );
}
