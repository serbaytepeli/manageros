import { useColorScheme } from 'react-native';

import { useSettings } from '../stores/settings';

export interface Palette {
  background: string; surface: string; surfaceAlt: string; border: string; text: string; textMuted: string;
  primary: string; onPrimary: string; danger: string; warning: string; success: string; info: string;
}

export const light: Palette = {
  background: '#F4F5F7', surface: '#FFFFFF', surfaceAlt: '#EEF0F4', border: '#D9DDE3', text: '#15191F', textMuted: '#5B6573',
  primary: '#1F4FD1', onPrimary: '#FFFFFF', danger: '#B42318', warning: '#B54708', success: '#067647', info: '#175CD3',
};

export const dark: Palette = {
  background: '#0E1116', surface: '#171B22', surfaceAlt: '#1F2530', border: '#2C3440', text: '#EEF1F5', textMuted: '#9AA4B2',
  primary: '#7A9BFF', onPrimary: '#0E1116', danger: '#F97066', warning: '#FDB022', success: '#47CD89', info: '#84ADFF',
};

export const spacing = { xs: 4, sm: 8, md: 12, lg: 16, xl: 24 } as const;
export const radius = { sm: 6, md: 10, lg: 14 } as const;

export function usePalette(): Palette {
  const scheme = useColorScheme();
  const pref = useSettings((s) => s.theme);
  const isDark = pref === 'DARK' || (pref === 'SYSTEM' && scheme === 'dark');
  return isDark ? dark : light;
}

export function useIsDark(): boolean {
  return usePalette() === dark;
}
