import { defaultPeriod, needsMember, ReportFormState, toGenerateRequest, validateReportForm, variantsFor } from '../reports/reportForm';

const base: ReportFormState = {
  reportType: 'ONE_TO_ONE_PREP', teamMemberId: null, strategicIdeaId: null, achievementId: null,
  periodStart: '2026-09-05', periodEnd: '2026-12-04', tone: 'BALANCED_CONSTRUCTIVE', variant: null, instructions: '',
};

describe('report form', () => {
  it('requires a member for employee reports', () => {
    expect(needsMember('ANNUAL_REVIEW')).toBe(true);
    expect(needsMember('WEEKLY_EXECUTIVE')).toBe(false);
    expect(validateReportForm(base)).toEqual(['member']);
    expect(validateReportForm({ ...base, teamMemberId: 'm' })).toEqual([]);
  });

  it('requires the linked record for strategy and achievement reports', () => {
    expect(validateReportForm({ ...base, reportType: 'STRATEGY_ANALYSIS' })).toEqual(['strategicIdea']);
    expect(validateReportForm({ ...base, reportType: 'ACHIEVEMENT_NARRATIVE' })).toEqual(['achievement']);
  });

  it('rejects an inverted period', () => {
    expect(validateReportForm({ ...base, teamMemberId: 'm', periodStart: '2026-12-05' })).toEqual(['period']);
  });

  it('computes default periods', () => {
    expect(defaultPeriod('WEEKLY_EXECUTIVE', '2026-12-04')).toEqual({ start: '2026-11-30', end: '2026-12-06' });
    expect(defaultPeriod('ANNUAL_REVIEW', '2026-12-04')).toEqual({ start: '2025-12-05', end: '2026-12-04' });
    expect(defaultPeriod('ONE_TO_ONE_PREP', '2026-12-04')).toEqual({ start: '2026-09-05', end: '2026-12-04' });
  });

  it('exposes variants only for narrative and strategy reports', () => {
    expect(variantsFor('ACHIEVEMENT_NARRATIVE')).toContain('EXECUTIVE_SUMMARY');
    expect(variantsFor('STRATEGY_ANALYSIS')).toContain('VISION_BUILDER');
    expect(variantsFor('ONE_TO_ONE_PREP')).toEqual([]);
  });

  it('strips fields that do not apply to the report type', () => {
    const req = toGenerateRequest({ ...base, reportType: 'STRATEGY_ANALYSIS', teamMemberId: 'm', strategicIdeaId: 's', variant: 'ROADMAP_BUILDER', instructions: '  ' }, 'en');
    expect(req).toMatchObject({
      reportType: 'STRATEGY_ANALYSIS', teamMemberId: null, strategicIdeaId: 's', periodStart: null, periodEnd: null,
      tone: null, variant: 'ROADMAP_BUILDER', instructions: null, language: 'en',
    });
  });
});
