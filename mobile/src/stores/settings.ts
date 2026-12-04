import { create } from 'zustand';

export type ThemePreference = 'SYSTEM' | 'LIGHT' | 'DARK';

interface SettingsState {
  theme: ThemePreference;
  setTheme: (theme: ThemePreference) => void;
}

export const useSettings = create<SettingsState>((set) => ({
  theme: 'SYSTEM',
  setTheme: (theme) => set({ theme }),
}));
