import { useEffect } from 'react';

import { usePreferences } from '../api/queries';
import { setLanguage } from '../i18n';
import { useSettings } from './settings';

/** Applies the server-side language and theme preferences once they are loaded. */
export function usePreferenceSync(enabled: boolean): void {
  const prefs = usePreferences();
  const setTheme = useSettings((s) => s.setTheme);
  useEffect(() => {
    if (enabled && prefs.data) {
      setLanguage(prefs.data.language);
      setTheme(prefs.data.theme);
    }
  }, [enabled, prefs.data, setTheme]);
}
