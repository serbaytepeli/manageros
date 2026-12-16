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
  router: { navigate: jest.fn(), push: jest.fn(), setParams: jest.fn() },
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

    expect(await screen.findByText('Yeni takip kaydı')).toBeTruthy();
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
    await waitFor(() => expect(analyze).toHaveBeenCalledWith(AHMET_SENTENCE, 'tr'));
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
    expect(screen.getByText(/Klavyedeki mikrofon/)).toBeTruthy();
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
