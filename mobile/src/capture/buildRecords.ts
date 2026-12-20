import type {
  AgendaCategory, ConfirmRecord, ImpactCategory, Instant, ISODate, Priority, Proposal, RecordType, Sentiment, TimeHorizon,
  UUID,
} from '../api/types';
import { IMPACT_CATEGORIES } from '../api/types';

/** Manager-editable state for one proposal. Nothing is sent unless `selected` is true. */
export interface ProposalEdit {
  selected: boolean;
  type: RecordType;
  title: string;
  description: string;
  teamMemberId: string | null;
  dueDate: string;
  sentiment: Sentiment;
  priority: Priority;
  agendaCategoryId: string | null;
  /** Explicit reminder (instant) or null; never invented on the client. */
  reminderAt: Instant | null;
  /** Existing follow-up for COMPLETE_FOLLOW_UP / RESCHEDULE_FOLLOW_UP. */
  targetFollowUpId: UUID | null;
  /** The AI could not tell who was meant; the manager must pick someone or explicitly choose "nobody". */
  memberUnresolved: boolean;
  /** The date words were too vague; the manager must pick a date or explicitly choose "no date". */
  dateUnresolved: boolean;
  /** The note did not make clear whether this is a task or an observation; the manager must choose. */
  typeUnresolved: boolean;
  /**
   * A reminder was asked for but its time (or day) is missing. Saving is blocked until the manager picks a time
   * or explicitly continues without the reminder, so the request is never dropped silently.
   */
  reminderPending: boolean;
  /** Day of the pending reminder (from the note, or chosen by the manager). */
  reminderDate: ISODate | null;
  /** Time of the pending reminder typed or chosen by the manager, "HH:mm". */
  reminderTime: string;
}

/** Types offered for quick correction in the compact preview. */
export const CORRECTABLE_TYPES: RecordType[] = ['FOLLOW_UP', 'OBSERVATION'];
const REMINDER_QUESTIONS = ['REMINDER_TIME_REQUIRED', 'AMBIGUOUS_REMINDER'];

/** Record types the manager can switch a proposal to while editing. */
export const CREATABLE_TYPES: RecordType[] = ['OBSERVATION', 'FOLLOW_UP', 'AGENDA_ITEM', 'ACHIEVEMENT', 'STRATEGIC_IDEA', 'MEETING_NOTE'];
export const FOLLOW_UP_ACTIONS: RecordType[] = ['COMPLETE_FOLLOW_UP', 'RESCHEDULE_FOLLOW_UP'];

export function initialEdit(p: Proposal): ProposalEdit {
  const memberQuestion = p.clarifications.includes('AMBIGUOUS_EMPLOYEE') || p.clarifications.includes('UNKNOWN_EMPLOYEE');
  const typeUnresolved = p.clarifications.includes('INTENT_UNCLEAR') && CORRECTABLE_TYPES.includes(p.type);
  const reminderPending = !p.reminderAt && p.clarifications.some((c) => REMINDER_QUESTIONS.includes(c));
  return {
    // Low-confidence proposals start unselected so they are an explicit opt-in. An unclear task/observation stays
    // selected but is blocked (see validateEdit) until the manager picks the type, like any other open question.
    selected: p.confidence >= 0.5 || typeUnresolved,
    type: p.type,
    title: p.title ?? '',
    // A task title already says what to do; the spoken sentence is not repeated as a description.
    description: p.type === 'FOLLOW_UP' ? (p.description ?? '') : (p.description ?? p.sourceText ?? ''),
    teamMemberId: p.teamMemberId,
    dueDate: p.dueDate ?? '',
    sentiment: p.sentiment ?? 'NEUTRAL',
    priority: p.priority ?? 'NORMAL',
    agendaCategoryId: p.agendaCategoryId,
    reminderAt: p.reminderAt ?? null,
    targetFollowUpId: p.targetFollowUp?.id ?? null,
    memberUnresolved: memberQuestion && !p.teamMemberId,
    dateUnresolved: p.clarifications.includes('AMBIGUOUS_DATE') && !p.dueDate,
    typeUnresolved,
    reminderPending,
    reminderDate: p.reminderDate ?? null,
    reminderTime: '',
  };
}

/**
 * Switches between task and observation before saving, keeping what was extracted: the title and person stay,
 * an observation gets the original sentence as its text, and a follow-up keeps its date and reminder state.
 */
export function switchType(e: ProposalEdit, p: Proposal, type: RecordType): Partial<ProposalEdit> {
  const patch: Partial<ProposalEdit> = { type, typeUnresolved: false, selected: true };
  if (type === 'OBSERVATION' && !e.description.trim()) {
    patch.description = p.description ?? p.sourceText ?? e.title;
  }
  if (type === 'OBSERVATION' && !p.sentiment) {
    patch.sentiment = 'NEUTRAL';
  }
  return patch;
}

const TIME = /^([01]\d|2[0-3]):([0-5]\d)$/;

/** Accepts "9", "09", "9:30", "09.30" and returns "HH:mm", or null. */
export function normalizeTime(input: string): string | null {
  const m = input.trim().replace('.', ':').match(/^(\d{1,2})(?::(\d{2}))?$/);
  if (!m) {
    return null;
  }
  const value = `${m[1].padStart(2, '0')}:${m[2] ?? '00'}`;
  return TIME.test(value) ? value : null;
}

/** The reminder instant for a local day and time on this device, or null if incomplete or invalid. */
export function reminderInstant(date: ISODate | null, time: string): Instant | null {
  const hhmm = normalizeTime(time);
  if (!date || !/^\d{4}-\d{2}-\d{2}$/.test(date) || !hhmm) {
    return null;
  }
  const [y, mo, d] = date.split('-').map(Number);
  const [h, mi] = hhmm.split(':').map(Number);
  return new Date(y, mo - 1, d, h, mi, 0, 0).toISOString();
}

/**
 * Applies a reminder answer. The reminder becomes real only when both day and time are known and in the future;
 * until then it stays pending and saving is blocked.
 */
export function answerReminder(e: ProposalEdit, answer: { date?: ISODate | null; time?: string; skip?: boolean }, now = new Date()): Partial<ProposalEdit> {
  if (answer.skip) {
    return { reminderPending: false, reminderAt: null, selected: true };
  }
  const date = answer.date !== undefined ? answer.date : e.reminderDate;
  const time = answer.time !== undefined ? answer.time : e.reminderTime;
  const at = reminderInstant(date, time);
  if (at && new Date(at).getTime() > now.getTime()) {
    return { reminderDate: date, reminderTime: time, reminderAt: at, reminderPending: false, selected: true };
  }
  return { reminderDate: date, reminderTime: time, reminderAt: null, reminderPending: true, selected: true };
}

/** Types that cannot be saved without a team member. */
export const MEMBER_REQUIRED: RecordType[] = ['OBSERVATION', 'MEETING_NOTE'];

export type EditIssue = 'title' | 'member' | 'category' | 'description' | 'date' | 'target' | 'type' | 'reminder';

export function validateEdit(e: ProposalEdit, categories: AgendaCategory[]): EditIssue[] {
  const issues: EditIssue[] = [];
  if (e.typeUnresolved) {
    issues.push('type');
  }
  if (e.reminderPending && (e.type === 'FOLLOW_UP' || e.type === 'RESCHEDULE_FOLLOW_UP')) {
    issues.push('reminder');
  }
  if (FOLLOW_UP_ACTIONS.includes(e.type)) {
    if (!e.targetFollowUpId) {
      issues.push('target');
    }
    if (e.type === 'RESCHEDULE_FOLLOW_UP' && !/^\d{4}-\d{2}-\d{2}$/.test(e.dueDate)) {
      issues.push('date');
    }
    return issues;
  }
  if (!e.title.trim()) {
    issues.push('title');
  }
  if ((MEMBER_REQUIRED.includes(e.type) && !e.teamMemberId) || (e.memberUnresolved && !e.teamMemberId)) {
    issues.push('member');
  }
  if (e.dateUnresolved && !e.dueDate) {
    issues.push('date');
  }
  if (e.type === 'AGENDA_ITEM' && !resolveCategory(e, categories)) {
    issues.push('category');
  }
  if ((e.type === 'OBSERVATION' || e.type === 'ACHIEVEMENT' || e.type === 'STRATEGIC_IDEA' || e.type === 'MEETING_NOTE') && !e.description.trim()) {
    issues.push('description');
  }
  if (e.dueDate && !/^\d{4}-\d{2}-\d{2}$/.test(e.dueDate)) {
    issues.push('date');
  }
  return issues;
}

function resolveCategory(e: ProposalEdit, categories: AgendaCategory[]): string | null {
  const enabled = categories.filter((c) => c.enabled);
  if (e.agendaCategoryId && enabled.some((c) => c.id === e.agendaCategoryId)) {
    return e.agendaCategoryId;
  }
  return null;
}

const clip = (s: string, max: number) => (s.length > max ? s.slice(0, max) : s);

function impactCategories(p: Proposal): ImpactCategory[] {
  return p.impactCategories.filter((c): c is ImpactCategory => (IMPACT_CATEGORIES as string[]).includes(c));
}

/** Builds the confirm payload for the selected, valid proposals. */
export function buildConfirmRecords(
  proposals: Proposal[], edits: Record<string, ProposalEdit>, categories: AgendaCategory[], today: ISODate,
): ConfirmRecord[] {
  const out: ConfirmRecord[] = [];
  for (const p of proposals) {
    const e = edits[p.proposalId];
    if (!e || !e.selected || validateEdit(e, categories).length > 0) {
      continue;
    }
    const title = clip(e.title.trim(), 200);
    const text = e.description.trim();
    const due = e.dueDate || null;
    const base = { type: e.type, proposalId: p.proposalId };
    switch (e.type) {
      case 'OBSERVATION':
        out.push({ ...base, observation: {
          teamMemberId: e.teamMemberId!, observedOn: today, title, originalText: clip(text, 8000), sentiment: e.sentiment,
          competencyIds: p.competencyIds, projectReference: p.projectReference,
        } });
        break;
      case 'FOLLOW_UP':
        out.push({ ...base, followUp: {
          title, description: text || null, teamMemberId: e.teamMemberId, projectReference: p.projectReference,
          priority: e.priority, dueDate: due, reminderAt: e.reminderAt, recurrence: 'NONE', remindUntilCompleted: false,
        } });
        break;
      case 'COMPLETE_FOLLOW_UP':
        out.push({ ...base, followUpAction: { followUpId: e.targetFollowUpId! } });
        break;
      case 'RESCHEDULE_FOLLOW_UP':
        out.push({ ...base, followUpAction: { followUpId: e.targetFollowUpId!, dueDate: due, reminderAt: e.reminderAt } });
        break;
      case 'AGENDA_ITEM':
        out.push({ ...base, agendaItem: {
          categoryId: resolveCategory(e, categories)!, title, description: text || null, priority: e.priority,
          projectReference: p.projectReference, status: 'IN_PROGRESS', relevantDate: today, targetDate: due, includeInReport: true,
        } });
        break;
      case 'ACHIEVEMENT':
        out.push({ ...base, achievement: {
          title, description: clip(text, 8000), achievedOn: due ?? today, projectReference: p.projectReference, problem: null,
          challenges: null, actions: null, teamContribution: null, managerContribution: null, result: null, evidence: null,
          impactCategories: impactCategories(p), metrics: [], teamMemberIds: e.teamMemberId ? [e.teamMemberId] : [],
          includeInReport: true,
        } });
        break;
      case 'STRATEGIC_IDEA':
        out.push({ ...base, strategicIdea: {
          title, description: clip(text, 8000), currentProblem: null, currentState: null, desiredState: null,
          projectReference: p.projectReference, strategicObjective: null,
          timeHorizon: (p.timeHorizon ?? 'ONE_YEAR') as TimeHorizon, targetAudience: 'PERSONAL', status: 'IDEA',
          expectedBenefits: null, dependencies: null, risks: null, tags: [], achievementIds: [], includeInReport: false,
        } });
        break;
      case 'MEETING_NOTE':
        out.push({ ...base, meetingNote: {
          teamMemberId: e.teamMemberId!, meetingDate: due ?? today, title, notes: clip(text, 8000),
        } });
        break;
    }
  }
  return out;
}
