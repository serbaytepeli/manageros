import i18n from '../i18n';
import { agendaCategoryLabel, competencyLabel, humanizeCode } from '../i18n/labels';

/** The built-in catalogue created by the server (DefaultCompetencies, AgendaService defaults). */
const COMPETENCY_CODES = [
  'PROACTIVITY', 'COMMUNICATION', 'OWNERSHIP', 'ACCOUNTABILITY', 'TEAMWORK', 'PROBLEM_SOLVING', 'TIME_MANAGEMENT',
  'LEADERSHIP', 'LEARNING_AND_DEVELOPMENT', 'DELIVERY_QUALITY', 'STAKEHOLDER_MANAGEMENT', 'TECHNICAL_COMPETENCY',
  'CODE_QUALITY', 'SOFTWARE_ARCHITECTURE', 'CODE_REVIEW', 'TESTING', 'SECURITY_AWARENESS', 'TECHNICAL_DEBT_MANAGEMENT',
  'TECHNICAL_MENTORING', 'ENGINEERING_PRODUCTIVITY', 'INNOVATION', 'ANALYSIS_QUALITY', 'BUSINESS_KNOWLEDGE',
  'REQUIREMENTS_MANAGEMENT', 'DOCUMENTATION', 'IMPACT_ANALYSIS', 'TEST_SCENARIO_QUALITY', 'STAKEHOLDER_COMMUNICATION',
  'PROCESS_IMPROVEMENT', 'REQUIREMENT_TRACEABILITY', 'BUSINESS_VALUE_AWARENESS',
];
const CATEGORY_CODES = ['CRITICAL_TOPICS', 'PROBLEMS_INCIDENTS', 'PROJECT_STATUS', 'OTHER_TOPICS', 'ACHIEVEMENTS',
  'RISKS_DEPENDENCIES', 'DECISIONS_SUPPORT', 'NEXT_WEEK_PRIORITIES'];
const UUID = '3232af7b-7ca9-4f47-bde7-11cf2131c5e7';

describe('catalogue labels', () => {
  const tr = i18n.getFixedT('tr');
  const en = i18n.getFixedT('en');

  it('shows built-in competencies (code, no name) by their Turkish and English names', () => {
    const builtIn = { id: UUID, code: 'PROACTIVITY', name: null };
    expect(competencyLabel(builtIn, tr)).toBe('Proaktiflik');
    expect(competencyLabel(builtIn, en)).toBe('Proactivity');
    const expected: Record<string, string> = {
      PROACTIVITY: 'Proaktiflik', COMMUNICATION: 'İletişim', OWNERSHIP: 'Sorumluluk alma', TEAMWORK: 'Takım çalışması',
      PROBLEM_SOLVING: 'Problem çözme', TIME_MANAGEMENT: 'Zaman yönetimi', TECHNICAL_COMPETENCY: 'Teknik yetkinlik',
      CODE_QUALITY: 'Kod kalitesi', ANALYSIS_QUALITY: 'Analiz kalitesi', BUSINESS_KNOWLEDGE: 'İş bilgisi',
    };
    for (const [code, label] of Object.entries(expected)) {
      expect(competencyLabel({ code, name: null }, tr)).toBe(label);
    }
  });

  it.each(['tr', 'en'] as const)('has a %s name for every built-in code', (lng) => {
    const t = i18n.getFixedT(lng);
    for (const code of COMPETENCY_CODES) {
      expect(i18n.exists(`competencyCodes.${code}`, { lng })).toBe(true);
      expect(competencyLabel({ code, name: null }, t)).not.toContain('_');
    }
    for (const code of CATEGORY_CODES) {
      expect(i18n.exists(`agendaCategoryCodes.${code}`, { lng })).toBe(true);
    }
  });

  it('keeps a name the manager typed', () => {
    expect(competencyLabel({ code: null, name: 'Müşteri odaklılık' }, tr)).toBe('Müşteri odaklılık');
    expect(competencyLabel({ code: 'PROACTIVITY', name: 'Girişkenlik' }, en)).toBe('Girişkenlik');
    expect(agendaCategoryLabel({ code: null, name: 'Bütçe' }, en)).toBe('Bütçe');
  });

  it('never shows the technical id', () => {
    expect(competencyLabel({ code: null, name: null }, tr)).toBe('—');
    expect(competencyLabel({ code: null, name: '   ' }, tr)).toBe('—');
    expect(competencyLabel(undefined, tr)).toBe('—');
    expect(agendaCategoryLabel({ code: 'NEW_SERVER_CODE', name: null }, en)).toBe('New server code');
    expect(humanizeCode('LEARNING_AND_DEVELOPMENT')).toBe('Learning and development');
  });

  it('shows built-in agenda categories by name', () => {
    expect(agendaCategoryLabel({ code: 'CRITICAL_TOPICS', name: null }, tr)).toBe('Kritik konular');
    expect(agendaCategoryLabel({ code: 'CRITICAL_TOPICS', name: null }, en)).toBe('Critical topics');
  });
});
