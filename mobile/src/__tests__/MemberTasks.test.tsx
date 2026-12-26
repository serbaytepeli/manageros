import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import '../i18n';
import MemberDetailScreen from '../app/(app)/member/[id]';
import { followUpApi } from '../api/endpoints';
import type { FollowUp } from '../api/types';
import { followUp } from '../test-utils/fixtures';

jest.mock('expo-router', () => ({
  router: { push: jest.fn(), back: jest.fn() },
  Stack: { Screen: () => null },
  useLocalSearchParams: () => ({ id: 'm-1' }),
}));
jest.mock('../api/endpoints', () => ({
  teamApi: {
    get: jest.fn(async () => ({
      member: {
        id: 'm-1', firstName: 'Ahmet', lastName: 'Yılmaz', displayName: null, fullName: 'Ahmet Yılmaz', role: 'SOFTWARE_DEVELOPER',
        seniority: null, customTitle: null, joinedOn: null, profileNotes: null, status: 'ACTIVE',
      },
      roleHistory: [],
    })),
  },
  observationApi: {
    coverage: jest.fn(async () => ({ totalObservations: 0, mostRecentObservation: null, sentimentDistribution: {}, warnings: [] })),
    search: jest.fn(async () => ({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 })),
  },
  meetingApi: { list: jest.fn(async () => []) },
  followUpApi: { search: jest.fn() },
}));

const { router } = jest.requireMock('expo-router');
const search = followUpApi.search as jest.Mock;
const page = (items: FollowUp[], totalItems = items.length) => ({ items, page: 0, size: 200, totalItems, totalPages: 1 });

const past = '2026-01-05';
const OPEN = [
  followUp({ id: 'f-late', title: 'Test raporunu hazırla', dueDate: past, overdue: true, teamMemberId: 'm-1', teamMemberName: 'Ahmet Yılmaz' }),
  followUp({ id: 'f-crit', title: 'İthalat işlemlerini tamamla', priority: 'CRITICAL', dueDate: '2099-01-02', teamMemberId: 'm-1', teamMemberName: 'Ahmet Yılmaz' }),
  followUp({ id: 'f-plain', title: 'Dokümanı güncelle', dueDate: null, teamMemberId: 'm-1', teamMemberName: 'Ahmet Yılmaz' }),
];
const DONE = [followUp({ id: 'f-done', title: 'Eski görev', status: 'COMPLETED', teamMemberId: 'm-1', teamMemberName: 'Ahmet Yılmaz' })];

async function renderScreen() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  await render(<QueryClientProvider client={client}><MemberDetailScreen /></QueryClientProvider>);
}

describe('Member detail tasks', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    search.mockImplementation(async (q: { view: string; status?: string; size: number }) => {
      if (q.view === 'OPEN') return page(OPEN);
      if (q.view === 'OVERDUE') return page(OPEN.filter((f) => f.overdue).slice(0, q.size), 1);
      if (q.view === 'COMPLETED') return page(DONE.slice(0, q.size), 2);
      return page([]);
    });
  });

  it('shows open, overdue and completed counts for this member only', async () => {
    await renderScreen();
    // All three counts load independently; wait for each (CI runners are slower than a laptop).
    await waitFor(() => {
      expect(screen.getByTestId('member-tasks-open-value')).toHaveTextContent('3');
      expect(screen.getByTestId('member-tasks-overdue-value')).toHaveTextContent('1');
      expect(screen.getByTestId('member-tasks-completed-value')).toHaveTextContent('2');
    }, { timeout: 5000 });
    for (const call of search.mock.calls) {
      expect(call[0].teamMemberId).toBe('m-1');
    }
    // Cancelled tasks are not counted as completed.
    expect(search).toHaveBeenCalledWith(expect.objectContaining({ view: 'COMPLETED', status: 'COMPLETED' }));
  });

  it('lists open tasks with due dates and marks critical ones', async () => {
    await renderScreen();
    expect(await screen.findByTestId('follow-up-f-crit', {}, { timeout: 5000 })).toHaveTextContent('Kritik', { exact: false });
    expect(screen.getByTestId('follow-up-f-late')).toHaveTextContent('gecikmiş', { exact: false });
    expect(screen.getByTestId('due-f-plain')).toHaveTextContent('Tarih yok');
    // The member's own name is not repeated on every row.
    expect(screen.getByTestId('follow-up-f-crit')).not.toHaveTextContent('Ahmet Yılmaz');
    await fireEvent.press(screen.getByTestId('follow-up-f-crit'));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/follow-up/[id]', params: { id: 'f-crit' } });
  });

  it('keeps completed tasks folded until asked', async () => {
    await renderScreen();
    const toggle = await screen.findByTestId('member-tasks-toggle-completed', {}, { timeout: 5000 });
    expect(toggle).toHaveTextContent('Tamamlananları göster (2)');
    expect(screen.queryByTestId('follow-up-f-done')).toBeNull();
    await fireEvent.press(toggle);
    expect(await screen.findByTestId('follow-up-f-done', {}, { timeout: 5000 })).toBeTruthy();
  });

  it('opens Smart Capture with the member preselected from "Görev ata"', async () => {
    await renderScreen();
    await fireEvent.press(await screen.findByTestId('member-assign-task', {}, { timeout: 5000 }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/member/assign', params: { memberId: 'm-1' } });
    // Observation and report actions stay.
    expect(screen.getByTestId('member-add-observation')).toBeTruthy();
  });

  it('says so when there are no open tasks', async () => {
    search.mockImplementation(async () => page([]));
    await renderScreen();
    expect(await screen.findByTestId('member-tasks-empty', {}, { timeout: 5000 })).toHaveTextContent('Açık görev yok.');
    expect(screen.queryByTestId('member-tasks-toggle-completed')).toBeNull();
  });
});
