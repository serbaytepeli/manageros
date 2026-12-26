import Ionicons from '@expo/vector-icons/Ionicons';
import { router } from 'expo-router';
import { Tabs } from 'expo-router/js-tabs';
import { ComponentProps } from 'react';
import { Pressable, type ColorValue } from 'react-native';
import { useTranslation } from 'react-i18next';

import { usePalette } from '../../../theme';

type IconName = ComponentProps<typeof Ionicons>['name'];

const icon = (name: IconName) =>
  function TabIcon({ color, size }: { color: ColorValue; size: number }) {
    return <Ionicons name={name} color={color as string} size={size} />;
  };

/** Microphone in every tab header: opens Yakala and starts listening right away. */
function VoiceButton() {
  const { t } = useTranslation();
  const p = usePalette();
  return (
    <Pressable
      testID="header-voice"
      accessibilityRole="button"
      accessibilityLabel={t('capture.voiceShortcut')}
      hitSlop={12}
      style={{ marginRight: 16 }}
      onPress={() => router.navigate({ pathname: '/capture', params: { voice: String(Date.now()) } })}
    >
      <Ionicons name="mic-circle" size={30} color={p.primary} />
    </Pressable>
  );
}

export default function TabsLayout() {
  const { t } = useTranslation();
  const p = usePalette();
  return (
    <Tabs
      screenOptions={{
        tabBarActiveTintColor: p.primary,
        tabBarInactiveTintColor: p.textMuted,
        tabBarStyle: { backgroundColor: p.surface, borderTopColor: p.border },
        headerStyle: { backgroundColor: p.surface },
        headerTintColor: p.text,
        headerRight: () => <VoiceButton />,
      }}
    >
      <Tabs.Screen name="index" options={{ title: t('tabs.today'), tabBarIcon: icon('sunny-outline') }} />
      <Tabs.Screen name="team" options={{ title: t('tabs.team'), tabBarIcon: icon('people-outline') }} />
      <Tabs.Screen name="capture" options={{ title: t('tabs.capture'), tabBarIcon: icon('mic-outline'), headerRight: () => null }} />
      <Tabs.Screen
        name="follow-ups"
        options={{ title: t('tabs.followUps'), tabBarIcon: icon('checkbox-outline') }}
        // Entering Takip from the tab bar always starts at "Tümü"; dashboard cards still pass their own view.
        listeners={{
          tabPress: (e) => {
            e.preventDefault();
            router.navigate({ pathname: '/follow-ups', params: { view: 'ALL', at: String(Date.now()) } });
          },
        }}
      />
      <Tabs.Screen name="more" options={{ title: t('tabs.more'), tabBarIcon: icon('ellipsis-horizontal-circle-outline') }} />
    </Tabs>
  );
}
