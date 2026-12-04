import { useMutation } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';

import { newIdempotencyKey } from '../../../api/client';
import { captureApi } from '../../../api/endpoints';
import { invalidateRecords, useActiveTeam, useCategories } from '../../../api/queries';
import type { CaptureDraft, Priority, RecordType, Sentiment } from '../../../api/types';
import { buildConfirmRecords, initialEdit, MEMBER_REQUIRED, ProposalEdit, validateEdit } from '../../../capture/buildRecords';
import { useVoiceCapture } from '../../../capture/useVoiceCapture';
import { MemberPicker } from '../../../components/form';
import { Body, Button, Card, Chip, Choice, Field, InlineError, Notice, Row, Screen, SectionTitle, Wrap } from '../../../components/ui';
import { deleteDraft, loadDraft, saveDraft } from '../../../drafts/draftStore';
import { today } from '../../../utils/date';

const DRAFT_ID = 'smart-capture';
const TYPES: RecordType[] = ['OBSERVATION', 'FOLLOW_UP', 'AGENDA_ITEM', 'ACHIEVEMENT', 'STRATEGIC_IDEA', 'MEETING_NOTE'];
const SENTIMENTS: Sentiment[] = ['POSITIVE', 'NEUTRAL', 'NEGATIVE'];
const PRIORITIES: Priority[] = ['NORMAL', 'HIGH', 'CRITICAL'];

export default function CaptureScreen() {
  const { t, i18n } = useTranslation();
  const lang = i18n.language === 'en' ? 'en' : 'tr';
  const team = useActiveTeam();
  const categories = useCategories();
  const [text, setText] = useState('');
  const [draft, setDraft] = useState<CaptureDraft | null>(null);
  const [edits, setEdits] = useState<Record<string, ProposalEdit>>({});
  const [notice, setNotice] = useState<string | null>(null);
  const [transcriptSimulated, setTranscriptSimulated] = useState(false);
  const confirmKey = useRef<string>(newIdempotencyKey());
  const loaded = useRef(false);

  // Restore and autosave the unsent text, encrypted on the device.
  useEffect(() => {
    void loadDraft(DRAFT_ID).then((saved) => {
      if (saved && !loaded.current) {
        setText(saved);
      }
      loaded.current = true;
    });
  }, []);
  useEffect(() => {
    if (!loaded.current) {
      return;
    }
    const handle = setTimeout(() => void saveDraft(DRAFT_ID, text), 600);
    return () => clearTimeout(handle);
  }, [text]);

  const transcribe = useMutation({
    mutationFn: (uri: string) => captureApi.transcribe(uri, 'audio/m4a', lang),
    onSuccess: (r) => {
      setTranscriptSimulated(r.simulated);
      setText((prev) => (prev.trim() ? `${prev.trim()}\n${r.text}` : r.text));
    },
  });
  const voice = useVoiceCapture(async (uri) => {
    await transcribe.mutateAsync(uri).catch(() => undefined);
  });

  const analyze = useMutation({
    mutationFn: () => captureApi.analyze(text.trim(), lang),
    onSuccess: (d) => {
      setDraft(d);
      setNotice(null);
      confirmKey.current = newIdempotencyKey();
      setEdits(Object.fromEntries(d.proposals.map((p) => [p.proposalId, initialEdit(p)])));
    },
  });

  const records = draft ? buildConfirmRecords(draft.proposals, edits, categories.data ?? [], today()) : [];

  const confirm = useMutation({
    mutationFn: () => captureApi.confirm(draft!.id, records, confirmKey.current),
    onSuccess: async (r) => {
      setNotice(t('capture.created', { count: r.created.length }));
      setDraft(null);
      setEdits({});
      setText('');
      await deleteDraft(DRAFT_ID);
      await invalidateRecords();
    },
  });
  const discard = useMutation({
    mutationFn: () => captureApi.discard(draft!.id),
    onSettled: () => {
      setDraft(null);
      setEdits({});
    },
  });

  const update = (id: string, patch: Partial<ProposalEdit>) => setEdits((e) => ({ ...e, [id]: { ...e[id], ...patch } }));
  const enabledCategories = (categories.data ?? []).filter((c) => c.enabled);

  return (
    <Screen>
      {notice ? <Notice tone="success">{notice}</Notice> : null}
      {!draft ? (
        <>
          <Field label={t('capture.title')} placeholder={t('capture.placeholder')} value={text} onChangeText={setText} multiline testID="capture-text" maxLength={6000} />
          <Body muted>{t('capture.draftSaved')}</Body>
          <Row>
            <Button
              variant="secondary" compact
              label={voice.recording ? t('capture.stop') : t('capture.record')}
              onPress={() => void (voice.recording ? voice.stop() : voice.start())}
              loading={transcribe.isPending}
              testID="capture-record"
            />
            {voice.recording ? <Body muted>{t('capture.recording', { seconds: voice.seconds })}</Body> : null}
          </Row>
          {voice.denied ? <Notice tone="warning">{t('capture.micDenied')}</Notice> : null}
          {transcriptSimulated ? <Notice tone="warning">{t('capture.simulatedTranscript')}</Notice> : null}
          <InlineError error={transcribe.error} />
          <Button label={analyze.isPending ? t('capture.analyzing') : t('capture.analyze')} onPress={() => analyze.mutate()}
            disabled={!text.trim()} loading={analyze.isPending} testID="capture-analyze" />
          <InlineError error={analyze.error} />
        </>
      ) : (
        <>
          <SectionTitle>{t('capture.proposals')}</SectionTitle>
          <Notice>{t('capture.proposalsHint')}</Notice>
          {draft.simulated ? <Notice tone="warning">{t('capture.simulated')}</Notice> : null}
          {draft.proposals.map((p) => {
            const e = edits[p.proposalId];
            if (!e) {
              return null;
            }
            const issues = validateEdit(e, categories.data ?? []);
            return (
              <Card key={p.proposalId} testID={`proposal-${p.proposalId}`}>
                <Row>
                  <Chip label={e.selected ? '✓' : '○'} selected={e.selected} onPress={() => update(p.proposalId, { selected: !e.selected })} testID={`proposal-toggle-${p.proposalId}`} />
                  <Body muted style={{ flex: 1, marginLeft: 8 }}>{t('capture.confidence', { value: Math.round(p.confidence * 100) })}</Body>
                  {p.needsClarification ? <Chip label={t('capture.needsClarification')} tone="warning" /> : null}
                </Row>
                <Wrap>
                  {TYPES.map((ty) => <Chip key={ty} label={t(`capture.types.${ty}`)} selected={e.type === ty} onPress={() => update(p.proposalId, { type: ty })} />)}
                </Wrap>
                <Field label={t('observations.titleField')} value={e.title} onChangeText={(v) => update(p.proposalId, { title: v })} error={issues.includes('title') ? t('common.required') : undefined} />
                <Field label={t('followUps.description')} value={e.description} onChangeText={(v) => update(p.proposalId, { description: v })} multiline
                  error={issues.includes('description') ? t('common.required') : undefined} />
                {p.unresolvedMention ? <Notice tone="warning">{t('capture.unresolved', { name: p.unresolvedMention })}</Notice> : null}
                {p.clarifications.map((c) => <Body key={c} muted>• {c}</Body>)}
                {(MEMBER_REQUIRED.includes(e.type) || e.type === 'FOLLOW_UP' || e.teamMemberId) ? (
                  <MemberPicker
                    label={issues.includes('member') ? `${t('capture.selectMember')} *` : t('observations.member')}
                    members={p.candidateMembers.length > 1 ? (team.data ?? []).filter((m) => p.candidateMembers.some((c) => c.id === m.id)) : team.data ?? []}
                    value={e.teamMemberId}
                    onChange={(v) => update(p.proposalId, { teamMemberId: v })}
                    allowEmpty
                  />
                ) : null}
                {e.type === 'OBSERVATION' ? (
                  <Choice label={t('observations.sentiment')} options={SENTIMENTS} value={e.sentiment} onChange={(v) => v && update(p.proposalId, { sentiment: v })} labelFor={(s) => t(`sentiment.${s}`)} />
                ) : null}
                {e.type === 'FOLLOW_UP' || e.type === 'AGENDA_ITEM' ? (
                  <Choice label={t('followUps.priority')} options={PRIORITIES} value={e.priority} onChange={(v) => v && update(p.proposalId, { priority: v })} labelFor={(x) => t(`priority.${x}`)} />
                ) : null}
                {e.type === 'AGENDA_ITEM' ? (
                  <Choice label={t('capture.category')} options={enabledCategories.map((c) => c.id)} value={e.agendaCategoryId}
                    onChange={(v) => update(p.proposalId, { agendaCategoryId: v })} labelFor={(id) => enabledCategories.find((c) => c.id === id)?.name ?? id} />
                ) : null}
                {e.type !== 'OBSERVATION' && e.type !== 'STRATEGIC_IDEA' ? (
                  <Field label={t('followUps.dueDate')} placeholder="YYYY-MM-DD" value={e.dueDate} autoCapitalize="none"
                    onChangeText={(v) => update(p.proposalId, { dueDate: v })} error={issues.includes('date') ? 'YYYY-MM-DD' : undefined}
                    hint={p.dueDateText ? `“${p.dueDateText}”` : undefined} />
                ) : null}
              </Card>
            );
          })}
          <InlineError error={confirm.error ?? discard.error} />
          <Button label={t('capture.confirmSelected', { count: records.length })} disabled={records.length === 0}
            loading={confirm.isPending} onPress={() => confirm.mutate()} testID="capture-confirm" />
          <Button variant="ghost" label={t('capture.discard')} onPress={() => discard.mutate()} loading={discard.isPending} />
        </>
      )}
    </Screen>
  );
}
