import Ionicons from '@expo/vector-icons/Ionicons';
import { useMutation } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { ComponentRef, useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Pressable, TextInput, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { newIdempotencyKey } from '../../../api/client';
import { captureApi } from '../../../api/endpoints';
import { invalidateRecords, useActiveTeam, useAiStatus, useCategories } from '../../../api/queries';
import type { CaptureDraft } from '../../../api/types';
import { buildConfirmRecords, initialEdit, ProposalEdit, validateEdit } from '../../../capture/buildRecords';
import { ProposalPreview } from '../../../capture/ProposalPreview';
import { useVoiceCapture } from '../../../capture/useVoiceCapture';
import { Body, Button, Field, InlineError, Notice, Row, Screen, SectionTitle } from '../../../components/ui';
import { ChatGptPlanBadge } from '../../../settings/ChatGptCard';
import { deleteDraft, loadDraft, saveDraft } from '../../../drafts/draftStore';
import { spacing, usePalette } from '../../../theme';
import { today } from '../../../utils/date';

const DRAFT_ID = 'smart-capture';

function clock(seconds: number) {
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
}

/**
 * Voice-first Smart Capture: speak or type → understand → confirm → save. Voice and typed input go through the
 * same analysis; nothing is saved until the manager confirms the compact preview once.
 *
 * Opened from a member's page (`/member/assign?memberId=…`) it is the same flow with that member preselected:
 * the note does not have to repeat the name, and the server assigns the task to the member.
 */
export default function CaptureScreen() {
  const { t, i18n } = useTranslation();
  const p = usePalette();
  const lang = i18n.language === 'en' ? 'en' : 'tr';
  const params = useLocalSearchParams<{ voice?: string; memberId?: string }>();
  const team = useActiveTeam();
  const memberId = params.memberId || undefined;
  const member = memberId ? team.data?.find((m) => m.id === memberId) : undefined;
  const draftId = memberId ? `${DRAFT_ID}-member` : DRAFT_ID;
  const categories = useCategories();
  const ai = useAiStatus();
  const [text, setText] = useState('');
  const [draft, setDraft] = useState<CaptureDraft | null>(null);
  const [edits, setEdits] = useState<Record<string, ProposalEdit>>({});
  const [editing, setEditing] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [transcriptSimulated, setTranscriptSimulated] = useState(false);
  const [dictationHint, setDictationHint] = useState(false);
  const confirmKey = useRef<string>(newIdempotencyKey());
  const inputRef = useRef<ComponentRef<typeof TextInput>>(null);
  const loaded = useRef(false);
  const handledVoiceParam = useRef<string | undefined>(undefined);

  // Restore and autosave the unsent text, encrypted on the device.
  useEffect(() => {
    void loadDraft(draftId).then((saved) => {
      if (saved && !loaded.current) {
        setText(saved);
      }
      loaded.current = true;
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  useEffect(() => {
    if (!loaded.current) {
      return;
    }
    const handle = setTimeout(() => void saveDraft(draftId, text), 600);
    return () => clearTimeout(handle);
  }, [text, draftId]);

  const analyze = useMutation({
    mutationFn: (input: string) => captureApi.analyze(input.trim(), lang, memberId),
    onSuccess: (d) => {
      setDraft(d);
      setEditing(false);
      setNotice(null);
      confirmKey.current = newIdempotencyKey();
      setEdits(Object.fromEntries(d.proposals.map((x) => [x.proposalId, initialEdit(x)])));
    },
  });

  const transcribe = useMutation({
    mutationFn: (uri: string) => captureApi.transcribe(uri, 'audio/m4a', lang),
    onSuccess: (r) => {
      setTranscriptSimulated(r.simulated);
      const spoken = r.text.trim();
      if (!spoken) {
        return;
      }
      const combined = text.trim() ? `${text.trim()}\n${spoken}` : spoken;
      setText(combined);
      // The transcript goes through exactly the same pipeline as typed text.
      analyze.mutate(combined);
    },
  });
  const voice = useVoiceCapture(async (uri) => {
    await transcribe.mutateAsync(uri).catch(() => undefined);
  });

  const speechAvailable = ai.data?.speechAvailable ?? false;
  const startVoice = () => {
    setNotice(null);
    if (!speechAvailable) {
      // No server-side speech-to-text configured: the iOS keyboard's dictation key still gives real voice input.
      setDictationHint(true);
      inputRef.current?.focus();
      return;
    }
    setDictationHint(false);
    void voice.start();
  };

  // The microphone button in the header opens this screen with ?voice=<nonce> and starts listening.
  useEffect(() => {
    if (params.voice && params.voice !== handledVoiceParam.current && ai.data && !draft) {
      handledVoiceParam.current = params.voice;
      startVoice();
      router.setParams({ voice: undefined });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [params.voice, ai.data, draft]);

  const allCategories = categories.data ?? [];
  const members = team.data ?? [];
  const records = draft ? buildConfirmRecords(draft.proposals, edits, allCategories, today()) : [];
  const blocked = draft
    ? draft.proposals.filter((x) => edits[x.proposalId]?.selected && validateEdit(edits[x.proposalId], allCategories).length > 0)
    : [];

  // Synchronous guard: a second tap before the re-render must not send a second request. The server also
  // rejects a repeated confirm (same Idempotency-Key, and the draft is no longer pending).
  const confirming = useRef(false);
  const confirm = useMutation({
    mutationFn: () => captureApi.confirm(draft!.id, records, confirmKey.current),
    onSettled: () => {
      confirming.current = false;
    },
    onSuccess: async (r) => {
      setNotice(t('capture.created', { count: r.created.length }));
      setDraft(null);
      setEdits({});
      setEditing(false);
      setText('');
      setTranscriptSimulated(false);
      await deleteDraft(draftId);
      // Refreshes dashboard, follow-up lists and (through useReminderSync) the scheduled reminders.
      await invalidateRecords();
      if (memberId) {
        // Back to the member's page, whose task list now shows the new task.
        router.back();
      }
    },
  });
  // Cancel drops the draft and the text; "edit text" drops the draft but keeps the text for correction.
  const discard = useMutation({
    mutationFn: (_keepText: boolean) => captureApi.discard(draft!.id),
    onSettled: (_r, _e, keepText) => {
      setDraft(null);
      setEdits({});
      setEditing(false);
      if (!keepText) {
        setText('');
        void deleteDraft(draftId);
      }
    },
  });

  const update = (id: string, patch: Partial<ProposalEdit>) => setEdits((e) => ({ ...e, [id]: { ...e[id], ...patch } }));
  const busy = voice.state === 'processing' || transcribe.isPending || analyze.isPending;

  if (draft) {
    return (
      <Screen>
        <SectionTitle>{t('capture.preview')}</SectionTitle>
        <Body muted testID="capture-transcript">{t('capture.youSaid', { text: draft.inputText })}</Body>
        {draft.simulated ? <Notice tone="warning">{t('capture.simulated')}</Notice> : null}
        {draft.proposals.length === 0 ? <Notice tone="warning">{t('capture.nothingFound')}</Notice> : null}
        {draft.proposals.map((x) => {
          const e = edits[x.proposalId];
          return e ? (
            <ProposalPreview key={x.proposalId} proposal={x} edit={e} issues={validateEdit(e, allCategories)}
              team={members} categories={allCategories} editing={editing} onChange={(patch) => update(x.proposalId, patch)}
              showToggle={draft.proposals.length > 1} />
          ) : null;
        })}
        {blocked.length > 0 ? <Notice tone="warning">{t('capture.answerQuestions')}</Notice> : null}
        <InlineError error={confirm.error ?? discard.error} />
        <Button
          label={records.length > 1 ? t('capture.confirmMany', { count: records.length }) : t('capture.confirm')}
          disabled={records.length === 0 || blocked.length > 0}
          loading={confirm.isPending} testID="capture-confirm"
          onPress={() => {
            if (!confirming.current) {
              confirming.current = true;
              confirm.mutate();
            }
          }}
        />
        <Row>
          <View style={{ flex: 1 }}>
            <Button variant="secondary" label={editing ? t('capture.doneEditing') : t('capture.edit')} onPress={() => setEditing(!editing)} testID="capture-edit" />
          </View>
          <View style={{ flex: 1 }}>
            <Button variant="ghost" label={t('common.cancel')} onPress={() => discard.mutate(false)} loading={discard.isPending} testID="capture-cancel" />
          </View>
        </Row>
        {editing ? (
          <Button variant="ghost" label={t('capture.editText')} onPress={() => discard.mutate(true)} testID="capture-edit-text" />
        ) : null}
      </Screen>
    );
  }

  return (
    <Screen>
      {notice ? <Notice tone="success">{notice}</Notice> : null}
      <ChatGptPlanBadge active={ai.data?.provider === 'chatgpt_subscription'} />
      {memberId ? (
        <View style={{ gap: spacing.xs }} testID="capture-member-context">
          <SectionTitle>{t('capture.forMember', { name: member ? (member.displayName || member.fullName) : '…' })}</SectionTitle>
          <Body muted>{t('capture.forMemberHint')}</Body>
        </View>
      ) : null}
      <View style={{ alignItems: 'center', gap: spacing.sm, paddingVertical: spacing.md }}>
        <Pressable
          testID="capture-mic"
          accessibilityRole="button"
          accessibilityLabel={voice.recording ? t('capture.stop') : t('capture.record')}
          accessibilityState={{ busy, disabled: busy }}
          disabled={busy}
          onPress={() => (voice.recording ? void voice.stop() : startVoice())}
          style={({ pressed }) => ({
            width: 88, height: 88, borderRadius: 44, alignItems: 'center', justifyContent: 'center',
            backgroundColor: voice.recording ? p.danger : p.primary, opacity: busy ? 0.6 : pressed ? 0.85 : 1,
          })}
        >
          {busy ? <ActivityIndicator color={p.onPrimary} />
            : <Ionicons name={voice.recording ? 'stop' : 'mic'} size={40} color={p.onPrimary} />}
        </Pressable>
        <Body muted testID="capture-voice-status">
          {voice.recording ? t('capture.listening', { time: clock(voice.seconds) })
            : voice.state === 'processing' || transcribe.isPending ? t('capture.transcribing')
              : analyze.isPending ? t('capture.analyzing')
                // Without server-side speech the button opens keyboard dictation; say so instead of promising recording.
                : speechAvailable ? t('capture.tapToSpeak') : t('capture.tapToDictate')}
        </Body>
        {voice.recording ? (
          <Row>
            <Button compact label={t('capture.stopAndUse')} onPress={() => void voice.stop()} testID="capture-stop" />
            <Button compact variant="ghost" label={t('common.cancel')} onPress={() => void voice.cancel()} testID="capture-cancel-recording" />
          </Row>
        ) : null}
      </View>
      {voice.denied ? <Notice tone="warning">{t('capture.micDenied')}</Notice> : null}
      {voice.failed ? <Notice tone="danger">{t('capture.micFailed')}</Notice> : null}
      {dictationHint ? (
        <Notice testID="capture-dictation-hint">{`${t('capture.dictationHint')} ${t('capture.dictationSteps')}`}</Notice>
      ) : null}
      {transcriptSimulated ? <Notice tone="warning">{t('capture.simulatedTranscript')}</Notice> : null}
      <InlineError error={transcribe.error} />

      <Field
        inputRef={inputRef}
        label={t('capture.title')} placeholder={t('capture.placeholder')} value={text} onChangeText={setText}
        multiline testID="capture-text" maxLength={6000}
      />
      <Body muted>{t('capture.draftSaved')}</Body>
      <Button label={analyze.isPending ? t('capture.analyzing') : t('capture.analyze')} onPress={() => analyze.mutate(text)}
        disabled={!text.trim() || busy} loading={analyze.isPending} testID="capture-analyze" />
      <InlineError error={analyze.error} />
      <Button variant="ghost" label={memberId ? t('capture.forMemberManual') : t('capture.manualEntry')} testID="capture-manual"
        onPress={() => router.push(memberId ? { pathname: '/follow-up/edit', params: { teamMemberId: memberId } } : '/follow-up/edit')} />
    </Screen>
  );
}
