import Ionicons from '@expo/vector-icons/Ionicons';
import { Href, router } from 'expo-router';
import { ComponentProps } from 'react';
import { useTranslation } from 'react-i18next';

import { Body, Card, Row, Screen } from '../../../components/ui';
import { usePalette } from '../../../theme';

type Entry = { key: string; href: Href; icon: ComponentProps<typeof Ionicons>['name'] };

const ENTRIES: Entry[] = [
  { key: 'more.observations', href: '/observations', icon: 'eye-outline' },
  { key: 'more.agenda', href: '/agenda', icon: 'calendar-outline' },
  { key: 'more.achievements', href: '/achievements', icon: 'trophy-outline' },
  { key: 'more.strategy', href: '/strategy', icon: 'compass-outline' },
  { key: 'more.reports', href: '/reports', icon: 'document-text-outline' },
  { key: 'more.coach', href: '/coach', icon: 'chatbubbles-outline' },
  { key: 'more.settings', href: '/settings', icon: 'settings-outline' },
  { key: 'more.privacy', href: '/settings/privacy', icon: 'shield-checkmark-outline' },
];

export default function MoreScreen() {
  const { t } = useTranslation();
  const p = usePalette();
  return (
    <Screen>
      {ENTRIES.map((e) => (
        <Card key={e.key} onPress={() => router.push(e.href)} testID={`more-${e.key}`}>
          <Row style={{ gap: 12 }}>
            <Ionicons name={e.icon} size={22} color={p.primary} />
            <Body style={{ flex: 1 }}>{t(e.key)}</Body>
            <Ionicons name="chevron-forward" size={18} color={p.textMuted} />
          </Row>
        </Card>
      ))}
    </Screen>
  );
}
