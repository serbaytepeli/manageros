import en from '../i18n/en';
import tr from '../i18n/tr';

function flatten(obj: object, prefix = ''): string[] {
  return Object.entries(obj).flatMap(([k, v]) => (typeof v === 'object' && v !== null ? flatten(v, `${prefix}${k}.`) : [`${prefix}${k}`]));
}

describe('translations', () => {
  it('has the same keys in Turkish and English', () => {
    expect(flatten(en).sort()).toEqual(flatten(tr).sort());
  });

  it('has no empty strings', () => {
    const values = (o: object): string[] => Object.values(o).flatMap((v) => (typeof v === 'object' ? values(v) : [v]));
    expect(values(tr).filter((v) => !v.trim())).toEqual([]);
    expect(values(en).filter((v) => !v.trim())).toEqual([]);
  });

  it('keeps notification copy generic (no interpolation of record data)', () => {
    for (const dict of [tr, en]) {
      for (const text of Object.values(dict.notifications)) {
        expect(text).not.toMatch(/\{\{/);
      }
    }
  });
});
