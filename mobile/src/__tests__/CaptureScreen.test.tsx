import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import '../i18n';
import CaptureScreen from '../app/(app)/(tabs)/capture';
import { captureApi } from '../api/endpoints';
import { invalidateRecords } from '../api/queries';
import type { CaptureDraft } from '../api/types';
import { proposal } from '../test-utils/fixtures';

const AHMET = { id: 'm-1', firstName: 'Ahmet', lastName: 'Demir', displayName: null, fullName: 'Ahmet Demir', role: 'SOFTWARE_DEVELOPER' };
const AYSE = { id: 'm-2', firstName: 'Ayşe', lastName: 'Yılmaz', displayName: null, fullName: 'Ayşe Yılmaz', role: 'SOFTWARE_DEVELOPER' };

const mockAiStatus = { speechAvailable: true };
const mockVoice = {
  start: jest.fn(), stop: jest.fn(), cancel: jest.fn(), state: 'idle', recording: false, seconds: 0, denied: false,
  failed: false, maxSeconds: 120,
};
let mockOnRecorded: ((uri: string) => Promise<void>) | null = null;
let mockParams: Record<string, string | undefined> = {};

jest.mock('expo-router', () => ({
  router: { navigate: jest.fn(), push: jest.fn(), setParams: jest.fn(), back: jest.fn() },
  useLocalSearchParams: () => mockParams,
}));
jest.mock('../api/endpoints', () => ({
  captureApi: { analyze: jest.fn(), confirm: jest.fn(), discard: jest.fn(), transcribe: jest.fn() },
}));
jest.mock('../api/client', () => ({ newIdempotencyKey: () => 'idem-key' }));
jest.mock('../api/queries', () => ({
  useActiveTeam: () => ({ data: [AHMET, AYSE], isPending: false }),
  useCategories: () => ({ data: [{ id: 'cat-1', name: 'Projeler', enabled: true }], isPending: false }),
  useAiStatus: () => ({ data: mockAiStatus, isPending: false }),
  invalidateRecords: jest.fn(async () => undefined),
  useChatGptStatus: () => ({ data: undefined }),
}));
jest.mock('../capture/useVoiceCapture', () => ({
  useVoiceCapture: (onRecorded: (uri: string) => Promise<void>) => {
    mockOnRecorded = onRecorded;
    return mockVoice;
  },
}));
jest.mock('../drafts/draftStore', () => ({
  loadDraft: jest.fn(async () => null),
  saveDraft: jest.fn(async () => true),
  deleteDraft: jest.fn(async () => undefined),
}));

const analyze = captureApi.analyze as jest.Mock;
const confirm = captureApi.confirm as jest.Mock;
const discard = captureApi.discard as jest.Mock;
const transcribe = captureApi.transcribe as jest.Mock;
const { router } = jest.requireMock('expo-router');

const AHMET_SENTENCE = 'Ahmet’e ithalat işlemleriyle ilgili cumaya kadar bitirmesi gereken bir görev verdim.';

function draftOf(...proposals: CaptureDraft['proposals']): CaptureDraft {
  return {
    id: 'd-1', status: 'PENDING_REVIEW', inputText: AHMET_SENTENCE, language: 'tr', simulated: true, provider: 'deterministic',
    model: 'manageros-rules-v1', createdAt: '2026-12-16T09:00:00Z', expiresAt: '2026-12-17T09:00:00Z', proposals,
  };
}
const ahmetTask = proposal({ teamMemberId: 'm-1', teamMemberName: 'Ahmet Demir' });

async function renderScreen() {
  const client = new QueryClient({ defaultOptions: { queries: { gcTime: Infinity }, mutations: { retry: false, gcTime: Infinity } } });
  await render(<QueryClientProvider client={client}><CaptureScreen /></QueryClientProvider>);
}

async function analyzeText(text = AHMET_SENTENCE) {
  await fireEvent.changeText(screen.getByTestId('capture-text'), text);
  await fireEvent.press(screen.getByTestId('capture-analyze'));
}

describe('Smart Capture screen', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockAiStatus.speechAvailable = true;
    mockParams = {};
    Object.assign(mockVoice, { state: 'idle', recording: false, denied: false, failed: false });
  });

  it('turns the Ahmet sentence into a compact preview and saves it with one confirmation', async () => {
    analyze.mockResolvedValue(draftOf(ahmetTask));
    confirm.mockResolvedValue({ draftId: 'd-1', created: [{ type: 'FOLLOW_UP', id: 'f-1', proposalId: 'p1', title: 'İthalat işlemlerini tamamla' }] });
    await renderScreen();
    await analyzeText();

    expect(await screen.findByText('Yeni görev')).toBeTruthy();
    expect(screen.getByTestId('proposal-title-p1')).toHaveTextContent('İthalat işlemlerini tamamla');
    expect(screen.getByTestId('proposal-member-p1')).toHaveTextContent('Ahmet Demir');
    expect(screen.getByTestId('proposal-due-p1')).toHaveTextContent('18 Aralık 2026, Cuma');
    expect(screen.queryByTestId('proposal-reminder-p1')).toBeNull();
    expect(screen.getByText('Onayla ve kaydet')).toBeTruthy();
    expect(confirm).not.toHaveBeenCalled();

    await fireEvent.press(screen.getByTestId('capture-confirm'));
    await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
    const [draftId, records, key] = confirm.mock.calls[0];
    expect(draftId).toBe('d-1');
    expect(key).toBe('idem-key');
    expect(records).toEqual([{
      type: 'FOLLOW_UP', proposalId: 'p1', followUp: {
        title: 'İthalat işlemlerini tamamla', description: null, teamMemberId: 'm-1', projectReference: null, priority: 'NORMAL',
        dueDate: '2026-12-18', reminderAt: null, recurrence: 'NONE', remindUntilCompleted: false,
      },
    }]);
    expect(await screen.findByText('1 kayıt oluşturuldu.')).toBeTruthy();
    expect(invalidateRecords).toHaveBeenCalled();
  });

  it('shows an explicit reminder in the preview', async () => {
    const reminderAt = new Date(2026, 11, 17, 9, 0).toISOString();
    analyze.mockResolvedValue(draftOf(proposal({ reminderAt, reminderText: 'perşembe sabahı saat dokuzda' })));
    await renderScreen();
    await analyzeText('Perşembe sabahı saat dokuzda bana hatırlat');
    expect(await screen.findByTestId('proposal-reminder-p1')).toHaveTextContent('17 Aralık 2026, Perşembe 09:00');
  });

  it('asks who was meant for an unknown name and blocks saving until answered', async () => {
    analyze.mockResolvedValue(draftOf(proposal({
      teamMemberId: null, teamMemberName: null, unresolvedMention: 'Zeynep', needsClarification: true, clarifications: ['UNKNOWN_EMPLOYEE'],
    })));
    confirm.mockResolvedValue({ draftId: 'd-1', created: [{ type: 'FOLLOW_UP', id: 'f-1', proposalId: 'p1', title: 'x' }] });
    await renderScreen();
    await analyzeText();
    expect(await screen.findByText('“Zeynep” ekibinizde yok. Kimi kastettiniz?')).toBeTruthy();
    expect(screen.getByTestId('capture-confirm')).toBeDisabled();

    await fireEvent.press(screen.getByTestId('answer-member-p1-m-2'));
    expect(screen.getByTestId('proposal-member-p1')).toHaveTextContent('Ayşe Yılmaz');
    await fireEvent.press(screen.getByTestId('capture-confirm'));
    await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
    expect(confirm.mock.calls[0][1][0].followUp.teamMemberId).toBe('m-2');
  });

  it('offers only the matching people when a name is ambiguous', async () => {
    analyze.mockResolvedValue(draftOf(proposal({
      teamMemberId: null, teamMemberName: null, candidateMembers: [{ id: 'm-1', name: 'Ahmet Demir' }, { id: 'm-2', name: 'Ayşe Yılmaz' }],
      needsClarification: true, clarifications: ['AMBIGUOUS_EMPLOYEE'],
    })));
    await renderScreen();
    await analyzeText();
    expect(await screen.findByText('Hangisini kastettiniz?')).toBeTruthy();
    expect(screen.getByTestId('answer-member-p1-m-1')).toBeTruthy();
    expect(screen.getByTestId('answer-member-p1-m-2')).toBeTruthy();
  });

  it('saves several records from one input with a single confirmation', async () => {
    analyze.mockResolvedValue(draftOf(
      ahmetTask,
      proposal({ proposalId: 'p2', type: 'OBSERVATION', title: 'Sunum', description: 'Ayşe sunumu iyi yönetti.', teamMemberId: 'm-2', teamMemberName: 'Ayşe Yılmaz', sentiment: 'POSITIVE', dueDate: null }),
    ));
    confirm.mockResolvedValue({ draftId: 'd-1', created: [] });
    await renderScreen();
    await analyzeText();
    expect(await screen.findByText('Onayla ve kaydet (2)')).toBeTruthy();
    await fireEvent.press(screen.getByTestId('capture-confirm'));
    await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
    expect(confirm.mock.calls[0][1].map((r: { type: string }) => r.type)).toEqual(['FOLLOW_UP', 'OBSERVATION']);
  });

  it('completes an identified existing follow-up', async () => {
    analyze.mockResolvedValue(draftOf(proposal({
      type: 'COMPLETE_FOLLOW_UP', teamMemberId: null, teamMemberName: null, dueDate: null,
      targetFollowUp: { id: 'f-9', title: 'Lisans yenileme onayı', teamMemberName: null, dueDate: '2026-12-20' },
    })));
    confirm.mockResolvedValue({ draftId: 'd-1', created: [] });
    await renderScreen();
    await analyzeText('Lisans yenileme onayı tamamlandı.');
    expect(await screen.findByText('Takibi tamamla')).toBeTruthy();
    expect(screen.getByTestId('proposal-target-p1')).toHaveTextContent('Lisans yenileme onayı');
    await fireEvent.press(screen.getByTestId('capture-confirm'));
    await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
    expect(confirm.mock.calls[0][1]).toEqual([{ type: 'COMPLETE_FOLLOW_UP', proposalId: 'p1', followUpAction: { followUpId: 'f-9' } }]);
  });

  it('cancel discards the draft and saves nothing', async () => {
    analyze.mockResolvedValue(draftOf(ahmetTask));
    discard.mockResolvedValue(undefined);
    await renderScreen();
    await analyzeText();
    await screen.findByTestId('proposal-p1');
    await fireEvent.press(screen.getByTestId('capture-cancel'));
    await waitFor(() => expect(discard).toHaveBeenCalledWith('d-1'));
    expect(confirm).not.toHaveBeenCalled();
    expect(await screen.findByTestId('capture-text')).toHaveProp('value', '');
  });

  it('sends one confirm request even when the button is pressed twice', async () => {
    analyze.mockResolvedValue(draftOf(ahmetTask));
    let resolve: (v: unknown) => void = () => undefined;
    confirm.mockReturnValue(new Promise((r) => { resolve = r; }));
    await renderScreen();
    await analyzeText();
    await screen.findByTestId('proposal-p1');
    await fireEvent.press(screen.getByTestId('capture-confirm'));
    await fireEvent.press(screen.getByTestId('capture-confirm'));
    expect(confirm).toHaveBeenCalledTimes(1);
    await act(async () => resolve({ draftId: 'd-1', created: [] }));
  });

  it('runs a transcript through the same analysis as typed text', async () => {
    transcribe.mockResolvedValue({ text: AHMET_SENTENCE, language: 'tr', simulated: false });
    analyze.mockResolvedValue(draftOf(ahmetTask));
    await renderScreen();
    await fireEvent.press(screen.getByTestId('capture-mic'));
    expect(mockVoice.start).toHaveBeenCalled();
    await act(async () => { await mockOnRecorded!('file:///tmp/rec.m4a'); });
    expect(transcribe).toHaveBeenCalledWith('file:///tmp/rec.m4a', 'audio/m4a', 'tr');
    await waitFor(() => expect(analyze).toHaveBeenCalledWith(AHMET_SENTENCE, 'tr', undefined));
    expect(await screen.findByTestId('capture-transcript')).toHaveTextContent(AHMET_SENTENCE, { exact: false });
  });

  it('shows stop and cancel while recording', async () => {
    Object.assign(mockVoice, { state: 'recording', recording: true, seconds: 5 });
    await renderScreen();
    expect(screen.getByTestId('capture-voice-status')).toHaveTextContent('0:05', { exact: false });
    await fireEvent.press(screen.getByTestId('capture-cancel-recording'));
    expect(mockVoice.cancel).toHaveBeenCalled();
    await fireEvent.press(screen.getByTestId('capture-stop'));
    expect(mockVoice.stop).toHaveBeenCalled();
  });

  it('falls back to keyboard dictation when server speech-to-text is not configured', async () => {
    mockAiStatus.speechAvailable = false;
    await renderScreen();
    await fireEvent.press(screen.getByTestId('capture-mic'));
    expect(mockVoice.start).not.toHaveBeenCalled();
    expect(screen.getByTestId('capture-dictation-hint')).toHaveTextContent(
      'Uygulama içi sesli komut henüz etkinleştirilmedi. Şimdilik klavyenizdeki mikrofonu kullanarak komutunuzu sesli olarak yazabilirsiniz.',
      { exact: false },
    );
    // The status under the button does not promise in-app recording when it is not available.
    expect(screen.getByTestId('capture-voice-status')).toHaveTextContent('Klavye mikrofonuyla sesli yazmak için dokunun');
    // Pressing again does not stack the message or show an error.
    await fireEvent.press(screen.getByTestId('capture-mic'));
    expect(screen.getAllByTestId('capture-dictation-hint')).toHaveLength(1);
    expect(screen.queryByText(/hata|error/i)).toBeNull();
  });

  it('does not show the dictation message when in-app speech is configured', async () => {
    await renderScreen();
    expect(screen.getByTestId('capture-voice-status')).toHaveTextContent('Konuşmak için dokunun');
    await fireEvent.press(screen.getByTestId('capture-mic'));
    expect(mockVoice.start).toHaveBeenCalledTimes(1);
    expect(screen.queryByTestId('capture-dictation-hint')).toBeNull();
  });

  it('shows type, member, title, priority and due date in the review', async () => {
    analyze.mockResolvedValue(draftOf(proposal({ priority: 'CRITICAL', title: 'SWIFT raporu gönder' })));
    await renderScreen();
    await analyzeText();
    expect(await screen.findByText('Yeni görev')).toBeTruthy();
    expect(screen.getByTestId('proposal-title-p1')).toHaveTextContent('SWIFT raporu gönder');
    expect(screen.getByTestId('proposal-member-p1')).toHaveTextContent('Ahmet Demir');
    expect(screen.getByTestId('proposal-priority-p1')).toHaveTextContent('Kritik');
    expect(screen.getByTestId('proposal-due-p1')).toHaveTextContent('18 Aralık 2026, Cuma');
  });

  it('asks whether an unclear note is a follow-up or an observation and saves the chosen type', async () => {
    analyze.mockResolvedValue(draftOf(proposal({
      type: 'OBSERVATION', title: 'Raporlar', sourceText: 'Ahmet raporlarla ilgilenmeli.', dueDate: null, dueDateText: null,
      confidence: 0.45, needsClarification: true, clarifications: ['INTENT_UNCLEAR'],
    })));
    confirm.mockResolvedValue({ draftId: 'd-1', created: [{ type: 'FOLLOW_UP', id: 'f-1', proposalId: 'p1', title: 'Raporlar' }] });
    await renderScreen();
    await analyzeText('Ahmet raporlarla ilgilenmeli.');

    expect(await screen.findByTestId('question-type-p1')).toBeTruthy();
    expect(screen.getByText('Bu bir takip mi, yoksa gözlem mi? Kaydetmeden önce seçin.')).toBeTruthy();
    expect(screen.getByTestId('type-suggestion-p1')).toHaveTextContent('Önerilen: Gözlem');
    expect(screen.getByTestId('capture-confirm')).toBeDisabled();

    await fireEvent.press(screen.getByTestId('type-FOLLOW_UP-p1'));
    expect(screen.queryByTestId('type-suggestion-p1')).toBeNull();
    expect(screen.getByTestId('proposal-title-p1')).toHaveTextContent('Raporlar');
    expect(screen.getByTestId('proposal-member-p1')).toHaveTextContent('Ahmet Demir');
    expect(screen.getByTestId('capture-confirm')).not.toBeDisabled();
    await fireEvent.press(screen.getByTestId('capture-confirm'));
    await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
    const records = confirm.mock.calls[0][1];
    expect(records).toHaveLength(1);
    expect(records[0]).toMatchObject({ type: 'FOLLOW_UP', followUp: { title: 'Raporlar', teamMemberId: 'm-1', dueDate: null } });
  });

  it('lets the manager correct a follow-up into an observation before saving', async () => {
    analyze.mockResolvedValue(draftOf(proposal({ sourceText: 'Ahmet toplantıda çok aktifti.', title: 'Toplantı' })));
    confirm.mockResolvedValue({ draftId: 'd-1', created: [{ type: 'OBSERVATION', id: 'o-1', proposalId: 'p1', title: 'Toplantı' }] });
    await renderScreen();
    await analyzeText('Ahmet toplantıda çok aktifti.');
    // The type is not asked for a clear note; Düzenle offers it.
    await fireEvent.press(await screen.findByTestId('capture-edit'));
    await fireEvent.press(screen.getByTestId('type-OBSERVATION-p1'));
    await fireEvent.press(screen.getByTestId('capture-confirm'));
    await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
    expect(confirm.mock.calls[0][1][0]).toMatchObject({
      type: 'OBSERVATION', observation: { teamMemberId: 'm-1', originalText: 'Ahmet toplantıda çok aktifti.', sentiment: 'NEUTRAL' },
    });
  });

  describe('one-confirmation card (voice-first)', () => {
    // Server answer for "Ahmet'e ithalat işlemleriyle ilgili bir görev verdim. Son gün olarak cumayı verdim. Perşembe günü
    // bana hatırlat. Konu çok kritik." said on Saturday 26 December 2026: no reminder time, so the default 09:00 was used.
    const fullCommand = () => proposal({
      title: 'İthalat işlemlerini tamamla', teamMemberName: 'Ahmet Demir', dueDate: '2027-01-01', dueDateText: 'cuma',
      priority: 'CRITICAL', reminderAt: new Date(2026, 11, 31, 9, 0).toISOString(), reminderDate: null, reminderText: 'perşembe',
      clarifications: ['REMINDER_DEFAULT_TIME'], needsClarification: false,
    });

    it('shows only what will be saved and saves with one tap, no manual fields', async () => {
      analyze.mockResolvedValue(draftOf(fullCommand()));
      confirm.mockResolvedValue({ draftId: 'd-1', created: [{ type: 'FOLLOW_UP', id: 'f-1', proposalId: 'p1', title: 'x' }] });
      await renderScreen();
      await analyzeText();

      expect(await screen.findByText('Yeni görev')).toBeTruthy();
      expect(screen.getByTestId('proposal-title-p1')).toHaveTextContent('İthalat işlemlerini tamamla');
      expect(screen.getByText('Sorumlu')).toBeTruthy();
      expect(screen.getByTestId('proposal-member-p1')).toHaveTextContent('Ahmet Demir');
      expect(screen.getByTestId('proposal-due-p1')).toHaveTextContent('1 Ocak 2027, Cuma');
      expect(screen.getByTestId('proposal-reminder-p1')).toHaveTextContent('31 Aralık 2026, Perşembe 09:00 · varsayılan saat');
      expect(screen.getByTestId('proposal-priority-p1')).toHaveTextContent('Kritik');
      // Nothing to answer and nothing technical on the card.
      for (const id of ['question-type-p1', 'question-member-p1', 'question-date-p1', 'question-reminder-p1', 'proposal-toggle-p1', 'edit-title-p1', 'edit-due-p1']) {
        expect(screen.queryByTestId(id)).toBeNull();
      }
      expect(screen.queryByText(/Güven|confidence|EMPLOYEE_/)).toBeNull();

      await fireEvent.press(screen.getByTestId('capture-confirm'));
      await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
      expect(confirm.mock.calls[0][1][0].followUp).toMatchObject({
        title: 'İthalat işlemlerini tamamla', teamMemberId: 'm-1', priority: 'CRITICAL', dueDate: '2027-01-01',
        reminderAt: new Date(2026, 11, 31, 9, 0).toISOString(),
      });
    });

    it('hides the normal priority, a missing due date and empty fields', async () => {
      analyze.mockResolvedValue(draftOf(proposal({ priority: 'NORMAL', dueDate: null, dueDateText: null })));
      await renderScreen();
      await analyzeText('Ahmet raporu hazırlasın.');
      expect(await screen.findByTestId('proposal-title-p1')).toBeTruthy();
      expect(screen.queryByTestId('proposal-priority-p1')).toBeNull();
      expect(screen.queryByTestId('proposal-due-p1')).toBeNull();
      expect(screen.queryByTestId('proposal-reminder-p1')).toBeNull();
      expect(screen.queryByText('Tarih yok')).toBeNull();
      expect(screen.getByTestId('capture-confirm')).not.toBeDisabled();
    });

    it('offers type, fields and the reminder time in Düzenle', async () => {
      analyze.mockResolvedValue(draftOf(fullCommand()));
      confirm.mockResolvedValue({ draftId: 'd-1', created: [{ type: 'FOLLOW_UP', id: 'f-1', proposalId: 'p1', title: 'x' }] });
      await renderScreen();
      await analyzeText();
      expect(await screen.findByTestId('proposal-reminder-p1')).toBeTruthy();
      expect(screen.queryByTestId('type-OBSERVATION-p1')).toBeNull();
      await fireEvent.press(screen.getByTestId('capture-edit'));
      expect(screen.getByTestId('type-OBSERVATION-p1')).toBeTruthy();
      expect(screen.getByTestId('edit-title-p1')).toBeTruthy();
      await fireEvent.press(screen.getByTestId('edit-reminder-p1-18:00'));
      expect(screen.getByTestId('proposal-reminder-p1')).toHaveTextContent('31 Aralık 2026, Perşembe 18:00');
      expect(screen.getByTestId('proposal-reminder-p1')).not.toHaveTextContent('varsayılan saat');
      await fireEvent.press(screen.getByTestId('capture-confirm'));
      await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
      expect(confirm.mock.calls[0][1][0].followUp.reminderAt).toBe(new Date(2026, 11, 31, 18, 0).toISOString());
    });

    it('does not add a reminder that was not asked for', async () => {
      analyze.mockResolvedValue(draftOf(proposal({ priority: 'CRITICAL' })));
      confirm.mockResolvedValue({ draftId: 'd-1', created: [{ type: 'FOLLOW_UP', id: 'f-1', proposalId: 'p1', title: 'x' }] });
      await renderScreen();
      await analyzeText();
      await fireEvent.press(await screen.findByTestId('capture-confirm'));
      await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
      expect(confirm.mock.calls[0][1][0].followUp.reminderAt).toBeNull();
    });

    it('keeps a save/skip choice when one note gives several records', async () => {
      analyze.mockResolvedValue(draftOf(
        proposal({ proposalId: 'p1', title: 'İthalat raporunu tamamla' }),
        proposal({ proposalId: 'p2', title: 'SWIFT analizini tamamla', teamMemberId: 'm-2', teamMemberName: 'Ayşe Yılmaz' }),
      ));
      await renderScreen();
      await analyzeText("Ahmet'e ithalat raporunu, Ayşe'ye SWIFT analizini atadım.");
      expect(await screen.findByTestId('proposal-toggle-p1')).toBeTruthy();
      expect(screen.getByTestId('proposal-toggle-p2')).toBeTruthy();
      expect(screen.getByText('Onayla ve kaydet (2)')).toBeTruthy();
    });
  });

  describe('task from a member page', () => {
    it('preselects the member, sends it with the analysis and returns to the member page', async () => {
      mockParams = { memberId: 'm-2' };
      analyze.mockResolvedValue(draftOf(proposal({ teamMemberId: 'm-2', teamMemberName: 'Ayşe Yılmaz', title: 'SWIFT analizini tamamla' })));
      confirm.mockResolvedValue({ draftId: 'd-1', created: [{ type: 'FOLLOW_UP', id: 'f-1', proposalId: 'p1', title: 'x' }] });
      await renderScreen();
      expect(screen.getByTestId('capture-member-context')).toHaveTextContent('Görev: Ayşe Yılmaz', { exact: false });
      await analyzeText('SWIFT analizini yarına kadar tamamlasın.');
      await waitFor(() => expect(analyze).toHaveBeenCalledWith('SWIFT analizini yarına kadar tamamlasın.', 'tr', 'm-2'));
      expect(await screen.findByTestId('proposal-member-p1')).toHaveTextContent('Ayşe Yılmaz');
      await fireEvent.press(screen.getByTestId('capture-confirm'));
      await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
      expect(confirm.mock.calls[0][1][0].followUp.teamMemberId).toBe('m-2');
      await waitFor(() => expect(router.back).toHaveBeenCalled());
      expect(invalidateRecords).toHaveBeenCalled();
    });

    it('keeps the manual form as an option, with the member filled in', async () => {
      mockParams = { memberId: 'm-2' };
      await renderScreen();
      await fireEvent.press(screen.getByTestId('capture-manual'));
      expect(router.push).toHaveBeenCalledWith({ pathname: '/follow-up/edit', params: { teamMemberId: 'm-2' } });
    });
  });

  describe('reminder without a time', () => {
    const pending = () => proposal({
      reminderAt: null, reminderDate: '2027-03-18', reminderText: 'perşembe', needsClarification: true,
      clarifications: ['REMINDER_TIME_REQUIRED'],
    });

    it('asks for a time and saves the reminder on the requested day', async () => {
      analyze.mockResolvedValue(draftOf(pending()));
      confirm.mockResolvedValue({ draftId: 'd-1', created: [{ type: 'FOLLOW_UP', id: 'f-1', proposalId: 'p1', title: 'x' }] });
      await renderScreen();
      await analyzeText('Perşembe bana hatırlat');
      expect(await screen.findByTestId('question-reminder-p1')).toHaveTextContent('Hatırlatma istediniz (perşembe) ama saat belirtilmedi', { exact: false });
      expect(screen.getByTestId('capture-confirm')).toBeDisabled();

      await fireEvent.press(screen.getByTestId('answer-reminder-p1-09:00'));
      expect(screen.queryByTestId('question-reminder-p1')).toBeNull();
      expect(screen.getByTestId('proposal-reminder-p1')).toHaveTextContent('18 Mart 2027, Perşembe 09:00');
      await fireEvent.press(screen.getByTestId('capture-confirm'));
      await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
      expect(confirm.mock.calls[0][1][0].followUp.reminderAt).toBe(new Date(2027, 2, 18, 9, 0).toISOString());
    });

    it('accepts a typed time', async () => {
      analyze.mockResolvedValue(draftOf(pending()));
      await renderScreen();
      await analyzeText('Perşembe bana hatırlat');
      await fireEvent.changeText(await screen.findByTestId('answer-reminder-time-p1'), '25:00');
      expect(screen.getByTestId('capture-confirm')).toBeDisabled();
      await fireEvent.changeText(screen.getByTestId('answer-reminder-time-p1'), '14:30');
      expect(screen.getByTestId('proposal-reminder-p1')).toHaveTextContent('14:30', { exact: false });
      expect(screen.getByTestId('capture-confirm')).not.toBeDisabled();
    });

    it('continues without the reminder only when the manager says so', async () => {
      analyze.mockResolvedValue(draftOf(pending()));
      confirm.mockResolvedValue({ draftId: 'd-1', created: [{ type: 'FOLLOW_UP', id: 'f-1', proposalId: 'p1', title: 'x' }] });
      await renderScreen();
      await analyzeText('Perşembe bana hatırlat');
      await fireEvent.press(await screen.findByTestId('answer-reminder-skip-p1'));
      await fireEvent.press(screen.getByTestId('capture-confirm'));
      await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
      expect(confirm.mock.calls[0][1][0].followUp.reminderAt).toBeNull();
    });
  });

  it('starts listening when opened from the header microphone', async () => {
    mockParams = { voice: '123' };
    await renderScreen();
    await waitFor(() => expect(mockVoice.start).toHaveBeenCalledTimes(1));
    expect(router.setParams).toHaveBeenCalledWith({ voice: undefined });
  });

  it('keeps manual entry available', async () => {
    await renderScreen();
    await fireEvent.press(screen.getByTestId('capture-manual'));
    expect(router.push).toHaveBeenCalledWith('/follow-up/edit');
  });

  it('shows a translated error when analysis fails', async () => {
    const { ApiError } = jest.requireActual('../api/errors');
    analyze.mockRejectedValue(new ApiError(409, { code: 'external-ai-consent-required' }));
    await renderScreen();
    await analyzeText('metin');
    expect(await screen.findByText('Harici yapay zekâ işlemesi için açık onayınız gerekiyor.')).toBeTruthy();
  });
});
