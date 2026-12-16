import type { FollowUp, Proposal } from '../api/types';

/** Fictional follow-up for tests. */
export function followUp(overrides: Partial<FollowUp> = {}): FollowUp {
  return {
    id: 'f-1', title: 'İthalat işlemlerini tamamla', description: null, teamMemberId: 'm-1', teamMemberName: 'Ahmet Demir',
    projectReference: null, observationId: null, strategicIdeaId: null, priority: 'NORMAL', status: 'OPEN',
    originalDueDate: null, dueDate: null, reminderAt: null, recurrence: 'NONE', remindUntilCompleted: false, overdue: false,
    deadlineChanged: false, completionNotes: null, completedAt: null, createdAt: '2026-12-01T09:00:00Z',
    updatedAt: '2026-12-01T09:00:00Z', version: 0,
    ...overrides,
  };
}

/** Fictional Smart Capture proposal for tests. */
export function proposal(overrides: Partial<Proposal> = {}): Proposal {
  return {
    proposalId: 'p1', type: 'FOLLOW_UP', title: 'İthalat işlemlerini tamamla', description: null, sourceText: null,
    teamMemberId: 'm-1', teamMemberName: 'Ahmet Demir', candidateMembers: [], unresolvedMention: null, sentiment: null,
    competencyIds: [], dueDate: '2026-12-18', dueDateText: 'cumaya kadar', priority: null, projectReference: null,
    impactCategories: [], agendaCategoryId: null, timeHorizon: null, confidence: 0.9, needsClarification: false,
    clarifications: [],
    ...overrides,
  };
}
