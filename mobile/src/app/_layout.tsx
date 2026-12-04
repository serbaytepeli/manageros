import '../i18n';

import { QueryClientProvider } from '@tanstack/react-query';
import { Stack } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { useEffect } from 'react';

import { bootstrapSession } from '../api/client';
import { queryClient } from '../api/queries';
import { Loading } from '../components/ui';
import { useIsDark } from '../theme';
import { useSession } from '../stores/session';

export default function RootLayout() {
  const status = useSession((s) => s.status);
  const isDark = useIsDark();

  useEffect(() => {
    void bootstrapSession();
  }, []);

  useEffect(() => {
    if (status === 'signedOut') {
      // Drop all cached server data when the session ends.
      queryClient.clear();
    }
  }, [status]);

  if (status === 'loading') {
    return <Loading />;
  }

  return (
    <QueryClientProvider client={queryClient}>
      <StatusBar style={isDark ? 'light' : 'dark'} />
      <Stack screenOptions={{ headerShown: false }}>
        <Stack.Protected guard={status === 'signedIn'}>
          <Stack.Screen name="(app)" />
        </Stack.Protected>
        <Stack.Protected guard={status !== 'signedIn'}>
          <Stack.Screen name="(auth)" />
        </Stack.Protected>
      </Stack>
    </QueryClientProvider>
  );
}
