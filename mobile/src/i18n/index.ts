import { getLocales } from 'expo-localization';
import { createInstance } from 'i18next';
import { initReactI18next } from 'react-i18next';

import en from './en';
import tr from './tr';

export type AppLanguage = 'tr' | 'en';

/** Turkish is the default; English is used only when the device's first language is English. */
export function detectLanguage(): AppLanguage {
  try {
    const code = getLocales()[0]?.languageCode;
    return code === 'en' ? 'en' : 'tr';
  } catch {
    return 'tr';
  }
}

const i18n = createInstance();

void i18n.use(initReactI18next).init({
  resources: { tr: { translation: tr }, en: { translation: en } },
  lng: detectLanguage(),
  fallbackLng: 'tr',
  interpolation: { escapeValue: false },
  returnNull: false,
});

export function setLanguage(lang: AppLanguage): void {
  void i18n.changeLanguage(lang);
}

export default i18n;
