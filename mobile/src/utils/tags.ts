/** Splits a comma-separated tag string, trimming, de-duplicating and applying the API limits (15 x 40 chars). */
export function parseTags(value: string): string[] {
  return [...new Set(value.split(',').map((s) => s.trim()).filter(Boolean).map((s) => s.slice(0, 40)))].slice(0, 15);
}
