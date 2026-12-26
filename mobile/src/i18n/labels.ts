import type { TFunction } from 'i18next';

/**
 * Display names for catalogue entries (competencies, agenda categories).
 *
 * Built-in entries are created by the server with a stable `code` and no `name`; the name a manager types for
 * a custom entry is stored in `name`. A technical id is never a label: when neither is usable the entry is
 * shown as "—".
 */
export interface Labelled { code?: string | null; name?: string | null }

/** "TECHNICAL_DEBT" → "Technical debt", for a built-in code that this app version does not know yet. */
export function humanizeCode(code: string): string {
  const words = code.toLowerCase().split('_').filter(Boolean);
  if (words.length === 0) {
    return '—';
  }
  const text = words.join(' ');
  return text.charAt(0).toUpperCase() + text.slice(1);
}

function label(entry: Labelled | null | undefined, t: TFunction, namespace: 'competencyCodes' | 'agendaCategoryCodes'): string {
  const name = entry?.name?.trim();
  if (name) {
    return name;
  }
  const code = entry?.code?.trim();
  if (code) {
    return t(`${namespace}.${code}`, { defaultValue: humanizeCode(code) });
  }
  return '—';
}

export const competencyLabel = (c: Labelled | null | undefined, t: TFunction) => label(c, t, 'competencyCodes');
export const agendaCategoryLabel = (c: Labelled | null | undefined, t: TFunction) => label(c, t, 'agendaCategoryCodes');
