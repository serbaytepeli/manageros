import { View } from 'react-native';
import { useTranslation } from 'react-i18next';

import type { AgendaCategory, Priority, Proposal, Sentiment, TeamMember } from '../api/types';
import { MemberPicker } from '../components/form';
import { Body, Card, Chip, Choice, Field, Notice, Row, Wrap } from '../components/ui';
import { spacing } from '../theme';
import { addDays, formatDateTime, formatLongDate, today } from '../utils/date';
import {
  answerReminder, CORRECTABLE_TYPES, CREATABLE_TYPES, EditIssue, FOLLOW_UP_ACTIONS, MEMBER_REQUIRED, normalizeTime, ProposalEdit,
  reminderInstant, switchType,
} from './buildRecords';
import { agendaCategoryLabel } from '../i18n/labels';

const SENTIMENTS: Sentiment[] = ['POSITIVE', 'NEUTRAL', 'NEGATIVE'];
const PRIORITIES: Priority[] = ['NORMAL', 'HIGH', 'CRITICAL'];
/** Clarifications that are only informative: the record can still be saved as shown. */
const NOTICES = ['REMINDER_IN_PAST', 'DATE_IN_PAST', 'FOLLOW_UP_NOT_FOUND'];
const REMINDER_TIMES = ['09:00', '12:00', '18:00'];

const pad = (n: number) => String(n).padStart(2, '0');
/** The device-local day ("YYYY-MM-DD") and time ("HH:mm") of an instant. */
function localDay(instant: string): string {
  const d = new Date(instant);
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}
function localTime(instant: string): string {
  const d = new Date(instant);
  return `${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

function Line({ label, value, testID }: { label: string; value: string; testID?: string }) {
  return (
    <Row style={{ alignItems: 'flex-start' }}>
      <Body muted style={{ width: 104 }}>{label}</Body>
      <Body style={{ flex: 1, fontWeight: '600' }} testID={testID}>{value}</Body>
    </Row>
  );
}

/**
 * Compact confirmation card for one proposal: only what will be saved, plus a short question when something is
 * genuinely unclear (who, which date, which existing task, task or observation, the time of a reminder). Empty
 * fields and defaults (no date, normal priority) are not shown; type buttons and full fields appear in edit mode.
 */
export function ProposalPreview({ proposal: p, edit: e, issues, team, categories, editing, onChange, showToggle = true }: {
  proposal: Proposal; edit: ProposalEdit; issues: EditIssue[]; team: TeamMember[]; categories: AgendaCategory[];
  editing: boolean; onChange: (patch: Partial<ProposalEdit>) => void;
  /** Whether to offer "save / skip" for this card; not needed when it is the only, selected proposal. */
  showToggle?: boolean;
}) {
  const { t, i18n } = useTranslation();
  const lang = i18n.language;
  const memberName = (id: string | null) => {
    const m = team.find((x) => x.id === id);
    return m ? (m.displayName || m.fullName) : (id && id === p.teamMemberId ? p.teamMemberName : null);
  };
  const isAction = FOLLOW_UP_ACTIONS.includes(e.type);
  const target = p.targetFollowUp?.id === e.targetFollowUpId
    ? p.targetFollowUp : (p.candidateFollowUps ?? []).find((c) => c.id === e.targetFollowUpId) ?? null;
  const answer = (patch: Partial<ProposalEdit>) => onChange({ ...patch, selected: true });
  const enabledCategories = categories.filter((c) => c.enabled);
  const memberChoices = p.candidateMembers.length > 1
    ? team.filter((m) => p.candidateMembers.some((c) => c.id === m.id)) : team;
  const correctable = CORRECTABLE_TYPES.includes(p.type) && !isAction;
  const chooseType = (ty: typeof e.type) => onChange(switchType(e, p, ty));
  const typedTime = e.reminderTime.trim();
  const timeInvalid = typedTime.length >= 4 && normalizeTime(typedTime) === null;
  // The reminder day was said but not the time: the manager's default time was used, and the card says so.
  const defaultTime = p.clarifications.includes('REMINDER_DEFAULT_TIME') && !!e.reminderAt && e.reminderAt === p.reminderAt;
  const reminderDay = e.reminderAt ? localDay(e.reminderAt) : null;

  return (
    <Card testID={`proposal-${p.proposalId}`}>
      <Row>
        <Body style={{ flex: 1, fontWeight: '700' }}>{t(`capture.heading.${e.type}`)}</Body>
        {showToggle || !e.selected ? (
          <Chip
            label={e.selected ? t('capture.willSave') : t('capture.skip')}
            selected={e.selected}
            onPress={() => onChange({ selected: !e.selected })}
            testID={`proposal-toggle-${p.proposalId}`}
          />
        ) : null}
      </Row>

      {/* Task or observation: asked only when the note did not make it clear (Düzenle can always change it). */}
      {correctable && !editing && issues.includes('type') ? (
        <View style={{ gap: spacing.xs }} testID={`question-type-${p.proposalId}`}>
          <Body>{t('capture.questions.type')}</Body>
          <Row style={{ alignItems: 'center' }}>
            <Body muted style={{ width: 104 }}>{t('capture.fields.type')}</Body>
            <Wrap>
              {CORRECTABLE_TYPES.map((ty) => (
                <Chip key={ty} testID={`type-${ty}-${p.proposalId}`} label={t(`capture.types.${ty}`)}
                  selected={!e.typeUnresolved && e.type === ty} onPress={() => chooseType(ty)} />
              ))}
            </Wrap>
          </Row>
          <Body muted testID={`type-suggestion-${p.proposalId}`}>{t('capture.questions.typeSuggested', { type: t(`capture.types.${e.type}`) })}</Body>
        </View>
      ) : null}

      {isAction ? (
        <>
          <Line label={t('capture.fields.record')} value={target ? target.title : '—'} testID={`proposal-target-${p.proposalId}`} />
          {target?.teamMemberName ? <Line label={t('capture.fields.member')} value={target.teamMemberName} /> : null}
          {e.type === 'RESCHEDULE_FOLLOW_UP' ? (
            <>
              {target?.dueDate ? <Line label={t('capture.fields.currentDue')} value={formatLongDate(target.dueDate, lang)} /> : null}
              <Line label={t('capture.fields.newDue')} value={e.dueDate ? formatLongDate(e.dueDate, lang) : '—'} testID={`proposal-due-${p.proposalId}`} />
            </>
          ) : null}
        </>
      ) : (
        <>
          <Line label={t(`capture.fields.title_${e.type}`)} value={e.title || '—'} testID={`proposal-title-${p.proposalId}`} />
          {e.teamMemberId || MEMBER_REQUIRED.includes(e.type) ? (
            <Line label={e.type === 'FOLLOW_UP' ? t('capture.fields.assignee') : t('capture.fields.member')}
              value={memberName(e.teamMemberId) ?? t('capture.noMember')} testID={`proposal-member-${p.proposalId}`} />
          ) : null}
          {(e.type === 'FOLLOW_UP' || e.type === 'AGENDA_ITEM') && e.dueDate ? (
            <Line label={t('capture.fields.due')} value={formatLongDate(e.dueDate, lang)} testID={`proposal-due-${p.proposalId}`} />
          ) : null}
          {e.type === 'OBSERVATION' ? <Line label={t('observations.sentiment')} value={t(`sentiment.${e.sentiment}`)} /> : null}
          {e.type === 'AGENDA_ITEM' ? (
            <Line label={t('capture.category')} value={agendaCategoryLabel(enabledCategories.find((c) => c.id === e.agendaCategoryId), t)} />
          ) : null}
        </>
      )}
      {e.reminderAt ? (
        <Line label={t('capture.fields.reminder')} testID={`proposal-reminder-${p.proposalId}`}
          value={defaultTime ? `${formatDateTime(e.reminderAt, lang)} · ${t('capture.defaultReminderTime')}` : formatDateTime(e.reminderAt, lang)} />
      ) : null}
      {(e.type === 'FOLLOW_UP' || e.type === 'AGENDA_ITEM') && e.priority !== 'NORMAL' ? (
        <Line label={t('followUps.priority')} value={t(`priority.${e.priority}`)} testID={`proposal-priority-${p.proposalId}`} />
      ) : null}

      {/* Questions: only what cannot be decided safely without the manager. */}
      {issues.includes('member') && !editing ? (
        <View style={{ gap: spacing.xs }} testID={`question-member-${p.proposalId}`}>
          <Body>{p.unresolvedMention && p.candidateMembers.length === 0
            ? t('capture.questions.unknownMember', { name: p.unresolvedMention })
            : p.candidateMembers.length > 1 ? t('capture.questions.whichMember') : t('capture.questions.member')}</Body>
          <Wrap>
            {memberChoices.slice(0, 12).map((m) => (
              <Chip key={m.id} testID={`answer-member-${p.proposalId}-${m.id}`} label={m.displayName || m.fullName}
                onPress={() => answer({ teamMemberId: m.id, memberUnresolved: false })} />
            ))}
            {!MEMBER_REQUIRED.includes(e.type) ? (
              <Chip label={t('capture.noMember')} onPress={() => answer({ teamMemberId: null, memberUnresolved: false })} />
            ) : null}
          </Wrap>
        </View>
      ) : null}
      {issues.includes('date') && !editing ? (
        <View style={{ gap: spacing.xs }} testID={`question-date-${p.proposalId}`}>
          <Body>{p.dueDateText ? t('capture.questions.dateFor', { text: p.dueDateText }) : t('capture.questions.date')}</Body>
          <Wrap>
            <Chip label={t('common.today')} onPress={() => answer({ dueDate: today(), dateUnresolved: false })} />
            <Chip label={t('capture.tomorrow')} onPress={() => answer({ dueDate: addDays(today(), 1), dateUnresolved: false })} />
            <Chip label={t('capture.inAWeek')} onPress={() => answer({ dueDate: addDays(today(), 7), dateUnresolved: false })} />
            {e.type !== 'RESCHEDULE_FOLLOW_UP' ? (
              <Chip label={t('followUps.noDueDate')} onPress={() => answer({ dueDate: '', dateUnresolved: false })} />
            ) : null}
          </Wrap>
        </View>
      ) : null}
      {issues.includes('target') && (p.candidateFollowUps ?? []).length > 1 ? (
        <View style={{ gap: spacing.xs }} testID={`question-target-${p.proposalId}`}>
          <Body>{t('capture.questions.whichFollowUp')}</Body>
          <Wrap>
            {(p.candidateFollowUps ?? []).map((c) => (
              <Chip key={c.id} testID={`answer-target-${p.proposalId}-${c.id}`}
                label={c.teamMemberName ? `${c.title} · ${c.teamMemberName}` : c.title}
                onPress={() => answer({ targetFollowUpId: c.id })} />
            ))}
          </Wrap>
        </View>
      ) : null}
      {issues.includes('reminder') ? (
        <View style={{ gap: spacing.xs }} testID={`question-reminder-${p.proposalId}`}>
          <Body>{e.reminderDate
            ? t('capture.questions.reminderTimeFor', { date: formatLongDate(e.reminderDate, lang), text: p.reminderText ?? '' })
            : t('capture.questions.reminderDay', { text: p.reminderText ?? '' })}</Body>
          {!e.reminderDate ? (
            <Wrap>
              <Chip label={t('common.today')} testID={`answer-reminder-day-${p.proposalId}-today`} onPress={() => onChange(answerReminder(e, { date: today() }))} />
              <Chip label={t('capture.tomorrow')} testID={`answer-reminder-day-${p.proposalId}-tomorrow`} onPress={() => onChange(answerReminder(e, { date: addDays(today(), 1) }))} />
              {e.dueDate ? <Chip label={formatLongDate(e.dueDate, lang)} onPress={() => onChange(answerReminder(e, { date: e.dueDate }))} /> : null}
            </Wrap>
          ) : null}
          <Wrap>
            {REMINDER_TIMES.map((time) => (
              <Chip key={time} label={time} testID={`answer-reminder-${p.proposalId}-${time}`}
                selected={e.reminderTime === time} onPress={() => onChange(answerReminder(e, { time }))} />
            ))}
          </Wrap>
          <Field label={t('capture.questions.reminderOtherTime')} placeholder={lang === 'tr' ? 'SS:DD' : 'HH:MM'} value={e.reminderTime} keyboardType="numbers-and-punctuation"
            onChangeText={(v) => onChange(answerReminder(e, { time: v }))} testID={`answer-reminder-time-${p.proposalId}`}
            error={timeInvalid ? t('capture.questions.reminderTimeInvalid')
              : e.reminderDate && normalizeTime(typedTime) && !e.reminderAt ? t('capture.clarifications.REMINDER_IN_PAST') : undefined} />
          <Chip label={t('capture.questions.reminderSkip')} testID={`answer-reminder-skip-${p.proposalId}`}
            onPress={() => onChange(answerReminder(e, { skip: true }))} />
        </View>
      ) : null}
      {issues.includes('title') && !editing ? (
        <Field
          label={p.clarifications.includes('CONTEXT_REQUIRED') ? t('capture.questions.topic') : t('capture.questions.title')}
          value={e.title} onChangeText={(v) => onChange({ title: v, selected: v.trim().length > 0 || e.selected })}
          testID={`answer-title-${p.proposalId}`}
        />
      ) : null}
      {p.clarifications.filter((c) => NOTICES.includes(c)).map((c) => (
        <Notice key={c} tone="warning">{t(`capture.clarifications.${c}`)}</Notice>
      ))}

      {editing && !isAction ? (
        <View style={{ gap: spacing.sm }}>
          <Wrap>
            {CREATABLE_TYPES.map((ty) => <Chip key={ty} label={t(`capture.types.${ty}`)} selected={!e.typeUnresolved && e.type === ty} onPress={() => chooseType(ty)} testID={`type-${ty}-${p.proposalId}`} />)}
          </Wrap>
          <Field label={t('observations.titleField')} value={e.title} onChangeText={(v) => onChange({ title: v })}
            error={issues.includes('title') ? t('common.required') : undefined} testID={`edit-title-${p.proposalId}`} />
          <Field label={t('followUps.description')} value={e.description} onChangeText={(v) => onChange({ description: v })} multiline
            error={issues.includes('description') ? t('common.required') : undefined} />
          <MemberPicker
            label={issues.includes('member') ? `${t('capture.selectMember')} *` : t('observations.member')}
            members={memberChoices} value={e.teamMemberId}
            onChange={(v) => onChange({ teamMemberId: v, memberUnresolved: false })} allowEmpty
          />
          {e.type === 'OBSERVATION' ? (
            <Choice label={t('observations.sentiment')} options={SENTIMENTS} value={e.sentiment} onChange={(v) => v && onChange({ sentiment: v })} labelFor={(s) => t(`sentiment.${s}`)} />
          ) : null}
          {e.type === 'FOLLOW_UP' || e.type === 'AGENDA_ITEM' ? (
            <Choice label={t('followUps.priority')} options={PRIORITIES} value={e.priority} onChange={(v) => v && onChange({ priority: v })} labelFor={(x) => t(`priority.${x}`)} />
          ) : null}
          {e.type === 'AGENDA_ITEM' ? (
            <Choice label={t('capture.category')} options={enabledCategories.map((c) => c.id)} value={e.agendaCategoryId}
              onChange={(v) => onChange({ agendaCategoryId: v })} labelFor={(id) => agendaCategoryLabel(enabledCategories.find((c) => c.id === id), t)} />
          ) : null}
          {e.type !== 'OBSERVATION' && e.type !== 'STRATEGIC_IDEA' ? (
            <Field label={t('followUps.dueDate')} placeholder="YYYY-MM-DD" value={e.dueDate} autoCapitalize="none"
              onChangeText={(v) => onChange({ dueDate: v, dateUnresolved: false })} error={issues.includes('date') ? 'YYYY-MM-DD' : undefined}
              hint={p.dueDateText ? `“${p.dueDateText}”` : undefined} testID={`edit-due-${p.proposalId}`} />
          ) : null}
          {e.reminderAt && reminderDay ? (
            <View style={{ gap: spacing.xs }}>
              <Body muted>{t('capture.fields.reminderTime')}</Body>
              <Wrap>
                {REMINDER_TIMES.map((time) => (
                  <Chip key={time} label={time} testID={`edit-reminder-${p.proposalId}-${time}`} selected={localTime(e.reminderAt!) === time}
                    onPress={() => onChange({ reminderAt: reminderInstant(reminderDay, time) ?? e.reminderAt })} />
                ))}
                <Chip label={t('capture.removeReminder')} testID={`edit-reminder-remove-${p.proposalId}`} onPress={() => onChange({ reminderAt: null })} />
              </Wrap>
            </View>
          ) : null}
        </View>
      ) : null}
      {editing && e.type === 'RESCHEDULE_FOLLOW_UP' ? (
        <Field label={t('capture.fields.newDue')} placeholder="YYYY-MM-DD" value={e.dueDate} autoCapitalize="none"
          onChangeText={(v) => onChange({ dueDate: v })} error={issues.includes('date') ? 'YYYY-MM-DD' : undefined} />
      ) : null}
    </Card>
  );
}
