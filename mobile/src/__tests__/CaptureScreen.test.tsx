import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import '../i18n';
import CaptureScreen from '../app/(app)/(tabs)/capture';
import { captureApi } from '../api/endpoints';
import type { CaptureDraft } from '../api/types';

const MEMBER = { id: 'm-1', firstName: 'Ayşe', lastName: 'Yılmaz', displayName: null, fullName: 'Ayşe Yılmaz', role: 'SOFTWARE_DEVELOPER' };

jest.mock('../api/endpoints', () => ({
  captureApi: { analyze: jest.fn(), confirm: jest.fn(), discard: jest.fn(), transcribe: jest.fn() },
}));
jest.mock('../api/client', () => ({ newIdempotencyKey: () => 'idem-key' }));
jest.mock('../api/queries', () => ({
  useActiveTeam: () => ({ data: [MEMBER], isPending: false }),
  useCategories: () => ({ data: [{ id: 'cat-1', name: 'Projeler', enabled: true }], isPending: false }),
  invalidateRecords: jest.fn(async () => undefined),
}));
jest.mock('../capture/useVoiceCapture', () => ({
  useVoiceCapture: () => ({ start: jest.fn(), stop: jest.fn(), recording: false, seconds: 0, denied: false }),
}));
jest.mock('../drafts/draftStore', () => ({
  loadDraft: jest.fn(async () => null),
  saveDraft: jest.fn(async () => true),
  deleteDraft: jest.fn(async () => undefined),
}));

const analyze = captureApi.analyze as jest.Mock;
const confirm = captureApi.confirm as jest.Mock;

const draft: CaptureDraft = {
  id: 'd-1', status: 'PENDING_REVIEW', inputText: 'x', language: 'tr', simulated: true, provider: 'deterministic', model: 'manageros-rules-v1',
  createdAt: '2026-12-04T09:00:00Z', expiresAt: '2026-12-05T09:00:00Z',
  proposals: [
    {
      proposalId: 'p1', type: 'OBSERVATION', title: 'Müşteri sunumu', description: 'Ayşe müşteri sunumunu çok iyi yönetti.',
      sourceText: null, teamMemberId: 'm-1', teamMemberName: 'Ayşe', candidateMembers: [], unresolvedMention: null, sentiment: 'POSITIVE',
      competencyIds: [], dueDate: null, dueDateText: null, priority: null, projectReference: null, impactCategories: [],
      agendaCategoryId: null, timeHorizon: null, confidence: 0.9, needsClarification: false, clarifications: [],
    },
    {
      proposalId: 'p2', type: 'FOLLOW_UP', title: 'Test raporunu iste', description: 'Mehmet’ten test raporunu iste.',
      sourceText: null, teamMemberId: null, teamMemberName: null, candidateMembers: [], unresolvedMention: 'Mehmet', sentiment: null,
      competencyIds: [], dueDate: '2026-12-11', dueDateText: 'Cuma’ya kadar', priority: 'NORMAL', projectReference: null,
      impactCategories: [], agendaCategoryId: null, timeHorizon: null, confidence: 0.4, needsClarification: true,
      clarifications: ['Mehmet kim?'],
    },
  ],
};

async function renderScreen() {
  const client = new QueryClient({ defaultOptions: { queries: { gcTime: Infinity }, mutations: { retry: false, gcTime: Infinity } } });
  await render(<QueryClientProvider client={client}><CaptureScreen /></QueryClientProvider>);
}

describe('Smart Capture screen', () => {
  beforeEach(() => {
    analyze.mockReset();
    confirm.mockReset();
  });

  it('analyzes text and shows proposals without creating anything', async () => {
    analyze.mockResolvedValue(draft);
    await renderScreen();
    await fireEvent.changeText(screen.getByTestId('capture-text'), 'Ayşe müşteri sunumunu çok iyi yönetti. Cuma’ya kadar Mehmet’ten test raporunu iste.');
    await fireEvent.press(screen.getByTestId('capture-analyze'));
    expect(await screen.findByTestId('proposal-p1')).toBeTruthy();
    expect(screen.getByText('“Mehmet” ekipte bulunamadı')).toBeTruthy();
    expect(screen.getByText('Kural tabanlı yerel motor kullanıldı (harici yapay zekâ yok).')).toBeTruthy();
    expect(confirm).not.toHaveBeenCalled();
    // Only the confident proposal is pre-selected.
    expect(screen.getByText('Seçilenleri kaydet (1)')).toBeTruthy();
  });

  it('confirms only the selected proposals with an idempotency key', async () => {
    analyze.mockResolvedValue(draft);
    confirm.mockResolvedValue({ draftId: 'd-1', created: [{ type: 'OBSERVATION', id: 'o-1', proposalId: 'p1', title: 'Müşteri sunumu' }] });
    await renderScreen();
    await fireEvent.changeText(screen.getByTestId('capture-text'), 'metin');
    await fireEvent.press(screen.getByTestId('capture-analyze'));
    await screen.findByTestId('proposal-p1');
    await fireEvent.press(screen.getByTestId('capture-confirm'));
    await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
    const [draftId, records, key] = confirm.mock.calls[0];
    expect(draftId).toBe('d-1');
    expect(key).toBe('idem-key');
    expect(records).toHaveLength(1);
    expect(records[0]).toMatchObject({ type: 'OBSERVATION', proposalId: 'p1', observation: { teamMemberId: 'm-1', sentiment: 'POSITIVE' } });
    expect(await screen.findByText('1 kayıt oluşturuldu.')).toBeTruthy();
  });

  it('lets the manager opt in to an ambiguous proposal', async () => {
    analyze.mockResolvedValue(draft);
    await renderScreen();
    await fireEvent.changeText(screen.getByTestId('capture-text'), 'metin');
    await fireEvent.press(screen.getByTestId('capture-analyze'));
    await screen.findByTestId('proposal-p2');
    await fireEvent.press(screen.getByTestId('proposal-toggle-p2'));
    expect(screen.getByText('Seçilenleri kaydet (2)')).toBeTruthy();
  });

  it('shows a translated error when analysis fails', async () => {
    const { ApiError } = jest.requireActual('../api/errors');
    analyze.mockRejectedValue(new ApiError(409, { code: 'external-ai-consent-required' }));
    await renderScreen();
    await fireEvent.changeText(screen.getByTestId('capture-text'), 'metin');
    await fireEvent.press(screen.getByTestId('capture-analyze'));
    expect(await screen.findByText('Harici yapay zekâ işlemesi için açık onayınız gerekiyor.')).toBeTruthy();
  });
});
