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
  it('selects confident proposals and leaves ambiguous ones unselected', () => {
    expect(initialEdit(proposal({})).selected).toBe(true);
    expect(initialEdit(proposal({ needsClarification: true })).selected).toBe(false);
    expect(initialEdit(proposal({ confidence: 0.3 })).selected).toBe(false);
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
