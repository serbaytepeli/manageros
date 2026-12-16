import type { AgendaCategory, Proposal } from '../api/types';
import { buildConfirmRecords, initialEdit, ProposalEdit, validateEdit } from '../capture/buildRecords';

const MEMBER = '11111111-1111-1111-1111-111111111111';
const CATEGORY: AgendaCategory = { id: 'cat-1', code: 'PROJECTS', name: 'Projeler', sortOrder: 1, enabled: true, builtIn: true, version: 0 };

function proposal(overrides: Partial<Proposal>): Proposal {
  return {
    proposalId: 'p1', type: 'OBSERVATION', title: 'Sunum', description: 'Ayşe müşteri sunumunu iyi yönetti.', sourceText: null,
    teamMemberId: MEMBER, teamMemberName: 'Ayşe', candidateMembers: [], unresolvedMention: null, sentiment: 'POSITIVE',
    competencyIds: [], dueDate: null, dueDateText: null, priority: null, projectReference: null, impactCategories: [],
    agendaCategoryId: null, timeHorizon: null, confidence: 0.9, needsClarification: false, clarifications: [],
    ...overrides,
  };
}

const build = (p: Proposal, patch: Partial<ProposalEdit> = {}) =>
  buildConfirmRecords([p], { [p.proposalId]: { ...initialEdit(p), ...patch } }, [CATEGORY], '2026-12-04');

describe('Smart Capture record building', () => {
  it('selects confident proposals and leaves low-confidence ones unselected', () => {
    expect(initialEdit(proposal({})).selected).toBe(true);
    expect(initialEdit(proposal({ confidence: 0.3 })).selected).toBe(false);
  });

  it('keeps a proposal with an open question selected but blocks it until answered', () => {
    const p = proposal({ type: 'FOLLOW_UP', teamMemberId: null, needsClarification: true, clarifications: ['UNKNOWN_EMPLOYEE'], unresolvedMention: 'Zeynep' });
    const e = initialEdit(p);
    expect(e.selected).toBe(true);
    expect(validateEdit(e, [CATEGORY])).toContain('member');
    expect(build(p)).toEqual([]);
    // Picking a person, or explicitly choosing "nobody", answers the question.
    expect(build(p, { teamMemberId: MEMBER })).toHaveLength(1);
    expect(build(p, { memberUnresolved: false })[0].followUp?.teamMemberId).toBeNull();
  });

  it('asks for a date when the spoken date was vague', () => {
    const p = proposal({ type: 'FOLLOW_UP', dueDate: null, dueDateText: 'gelecek hafta', clarifications: ['AMBIGUOUS_DATE'] });
    expect(validateEdit(initialEdit(p), [CATEGORY])).toContain('date');
    expect(build(p, { dueDate: '2026-12-11' })[0].followUp?.dueDate).toBe('2026-12-11');
    expect(build(p, { dateUnresolved: false })[0].followUp?.dueDate).toBeNull();
  });

  it('builds the primary voice scenario without inventing details', () => {
    const p = proposal({ type: 'FOLLOW_UP', title: 'İthalat işlemlerini tamamla', description: null, dueDate: '2026-12-18', priority: null });
    const [r] = build(p);
    expect(r.followUp).toEqual({
      title: 'İthalat işlemlerini tamamla', description: null, teamMemberId: MEMBER, projectReference: null,
      priority: 'NORMAL', dueDate: '2026-12-18', reminderAt: null, recurrence: 'NONE', remindUntilCompleted: false,
    });
  });

  it('passes an explicit reminder through unchanged', () => {
    const [r] = build(proposal({ type: 'FOLLOW_UP', reminderAt: '2026-12-17T06:00:00Z' }));
    expect(r.followUp?.reminderAt).toBe('2026-12-17T06:00:00Z');
  });

  it('completes or reschedules only an identified follow-up', () => {
    const target = { id: 'f-9', title: 'Lisans yenileme onayı', teamMemberName: null, dueDate: '2026-12-20' };
    const complete = proposal({ type: 'COMPLETE_FOLLOW_UP', teamMemberId: null, targetFollowUp: target });
    expect(build(complete)).toEqual([{ type: 'COMPLETE_FOLLOW_UP', proposalId: 'p1', followUpAction: { followUpId: 'f-9' } }]);

    const unknown = proposal({ type: 'COMPLETE_FOLLOW_UP', teamMemberId: null, clarifications: ['AMBIGUOUS_FOLLOW_UP'] });
    expect(validateEdit(initialEdit(unknown), [CATEGORY])).toEqual(['target']);
    expect(build(unknown, { targetFollowUpId: 'f-9' })).toHaveLength(1);

    const move = proposal({ type: 'RESCHEDULE_FOLLOW_UP', teamMemberId: null, targetFollowUp: target, dueDate: '2026-12-21' });
    expect(build(move)[0].followUpAction).toEqual({ followUpId: 'f-9', dueDate: '2026-12-21', reminderAt: null });
    expect(build(move, { dueDate: '' })).toEqual([]);
  });

  it('builds an observation dated today', () => {
    const [r] = build(proposal({}));
    expect(r.type).toBe('OBSERVATION');
    expect(r.observation).toMatchObject({ teamMemberId: MEMBER, observedOn: '2026-12-04', title: 'Sunum', sentiment: 'POSITIVE' });
  });

  it('never sends unselected proposals', () => {
    expect(build(proposal({}), { selected: false })).toEqual([]);
  });

  it('requires a team member for observations and meeting notes', () => {
    const p = proposal({ teamMemberId: null });
    expect(validateEdit(initialEdit(p), [CATEGORY])).toContain('member');
    expect(build(p)).toEqual([]);
    expect(build(p, { teamMemberId: MEMBER })).toHaveLength(1);
  });

  it('builds a follow-up with an optional member and due date', () => {
    const [r] = build(proposal({ type: 'FOLLOW_UP', teamMemberId: null, dueDate: '2026-12-11', priority: 'HIGH' }));
    expect(r.followUp).toMatchObject({ title: 'Sunum', dueDate: '2026-12-11', priority: 'HIGH', teamMemberId: null, recurrence: 'NONE' });
  });

  it('requires an enabled agenda category', () => {
    const p = proposal({ type: 'AGENDA_ITEM', agendaCategoryId: null });
    expect(build(p)).toEqual([]);
    const [r] = build(p, { agendaCategoryId: 'cat-1' });
    expect(r.agendaItem).toMatchObject({ categoryId: 'cat-1', relevantDate: '2026-12-04', status: 'IN_PROGRESS', includeInReport: true });
  });

  it('filters unknown impact categories for achievements', () => {
    const [r] = build(proposal({ type: 'ACHIEVEMENT', impactCategories: ['COST_REDUCTION', 'MADE_UP'] }));
    expect(r.achievement?.impactCategories).toEqual(['COST_REDUCTION']);
    expect(r.achievement?.achievedOn).toBe('2026-12-04');
  });

  it('defaults strategic ideas to a personal one-year idea', () => {
    const [r] = build(proposal({ type: 'STRATEGIC_IDEA', teamMemberId: null }));
    expect(r.strategicIdea).toMatchObject({ status: 'IDEA', timeHorizon: 'ONE_YEAR', targetAudience: 'PERSONAL' });
  });

  it('rejects blank titles and malformed dates', () => {
    const e = { ...initialEdit(proposal({ type: 'FOLLOW_UP' })), title: '  ', dueDate: '11/12/2026' };
    expect(validateEdit(e, [CATEGORY])).toEqual(expect.arrayContaining(['title', 'date']));
  });

  it('honours a manager-changed record type', () => {
    const [r] = build(proposal({}), { type: 'FOLLOW_UP' });
    expect(r.type).toBe('FOLLOW_UP');
    expect(r.observation).toBeUndefined();
    expect(r.followUp).toBeDefined();
  });
});
