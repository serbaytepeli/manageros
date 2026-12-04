import type { GenerateReportRequest, ISODate, ReportTone, ReportType } from '../api/types';
import { ACHIEVEMENT_FORMATS, EMPLOYEE_REPORT_TYPES, STRATEGY_MODES } from '../api/types';
import { addDays, monthsAgo, weekRange } from '../utils/date';

export interface ReportFormState {
  reportType: ReportType;
  teamMemberId: string | null;
  strategicIdeaId: string | null;
  achievementId: string | null;
  periodStart: string;
  periodEnd: string;
  tone: ReportTone | null;
  variant: string | null;
  instructions: string;
}

export function needsMember(type: ReportType): boolean {
  return EMPLOYEE_REPORT_TYPES.includes(type);
}

export function variantsFor(type: ReportType): readonly string[] {
  if (type === 'ACHIEVEMENT_NARRATIVE') {
    return ACHIEVEMENT_FORMATS;
  }
  if (type === 'STRATEGY_ANALYSIS') {
    return STRATEGY_MODES;
  }
  return [];
}

/** Default period per report type, mirroring the server defaults. */
export function defaultPeriod(type: ReportType, today: ISODate): { start: ISODate; end: ISODate } {
  switch (type) {
    case 'WEEKLY_EXECUTIVE':
      return weekRange(today);
    case 'ANNUAL_REVIEW':
    case 'SELF_PERFORMANCE':
      return { start: addDays(monthsAgo(today, 12), 1), end: today };
    case 'MID_YEAR_REVIEW':
      return { start: addDays(monthsAgo(today, 6), 1), end: today };
    default:
      return { start: addDays(monthsAgo(today, 3), 1), end: today };
  }
}

export type FormIssue = 'member' | 'strategicIdea' | 'achievement' | 'period';

export function validateReportForm(f: ReportFormState): FormIssue[] {
  const issues: FormIssue[] = [];
  if (needsMember(f.reportType) && !f.teamMemberId) {
    issues.push('member');
  }
  if (f.reportType === 'STRATEGY_ANALYSIS' && !f.strategicIdeaId) {
    issues.push('strategicIdea');
  }
  if (f.reportType === 'ACHIEVEMENT_NARRATIVE' && !f.achievementId) {
    issues.push('achievement');
  }
  if (f.periodStart && f.periodEnd && f.periodStart > f.periodEnd) {
    issues.push('period');
  }
  return issues;
}

export function toGenerateRequest(f: ReportFormState, language: 'tr' | 'en'): GenerateReportRequest {
  const usesPeriod = f.reportType !== 'STRATEGY_ANALYSIS' && f.reportType !== 'ACHIEVEMENT_NARRATIVE';
  return {
    reportType: f.reportType,
    teamMemberId: needsMember(f.reportType) ? f.teamMemberId : null,
    strategicIdeaId: f.reportType === 'STRATEGY_ANALYSIS' ? f.strategicIdeaId : null,
    achievementId: f.reportType === 'ACHIEVEMENT_NARRATIVE' ? f.achievementId : null,
    periodStart: usesPeriod ? f.periodStart || null : null,
    periodEnd: usesPeriod ? f.periodEnd || null : null,
    language,
    tone: needsMember(f.reportType) ? f.tone : null,
    variant: variantsFor(f.reportType).length > 0 ? f.variant : null,
    instructions: f.instructions.trim() || null,
  };
}
