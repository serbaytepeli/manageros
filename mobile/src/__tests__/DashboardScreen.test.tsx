import { QueryClientProvider } from '@tanstack/react-query';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import '../i18n';
import TodayScreen from '../app/(app)/(tabs)/index';
import { dashboardApi } from '../api/endpoints';
import { ApiError } from '../api/errors';
import { queryClient } from '../api/queries';
import type { Briefing, Dashboard, FollowUp } from '../api/types';
import { followUp } from '../test-utils/fixtures';

jest.mock('expo-router', () => ({ router: { navigate: jest.fn(), push: jest.fn() } }));
jest.mock('../api/endpoints', () => ({
  dashboardApi: { get: jest.fn(), briefing: jest.fn() },
  agendaApi: {}, aiApi: {}, competencyApi: {}, preferencesApi: {}, teamApi: {},
}));

const { router } = jest.requireMock('expo-router');
const getDashboard = dashboardApi.get as jest.Mock;
const getBriefing = dashboardApi.briefing as jest.Mock;
const TODAY = '2026-12-16';

const overdue3 = followUp({ id: 'o3', title: 'Bütçe taslağı', dueDate: '2026-12-13', overdue: true });
const dueToday = followUp({ id: 't1', title: 'Sprint notları', dueDate: TODAY });
const dueTomorrowCritical = followUp({ id: 'c1', title: 'Sunucu yenileme', dueDate: '2026-12-17', priority: 'CRITICAL' });
const waiting = followUp({ id: 'w1', title: 'Tedarikçi yanıtı', status: 'WAITING_FOR_RESPONSE', dueDate: '2026-12-22' });

function dashboard(counts: Partial<Dashboard['followUpCounts']> = {}): Dashboard {
  return {
    today: TODAY, timeZone: 'Europe/Istanbul', activeTeamMembers: 4,
    followUpCounts: { today: 1, overdue: 1, upcoming: 2, critical: 1, waiting: 1, open: 4, ...counts },
    todayFollowUps: [dueToday], overdueFollowUps: [overdue3], criticalFollowUps: [dueTomorrowCritical], pendingResponses: [waiting],
    recentObservations: [], weeklyAgendaItems: 0, recentAchievements: [], activeStrategicIdeas: 0, strategicIdeas: [],
    recentReports: [], weeklyReportReminder: { due: false, weekStart: '2026-12-14', weekEnd: '2026-12-20', lastWeeklyReportAt: null },
  };
}
function briefing(extra: Partial<Briefing> = {}): Briefing {
  return {
    date: TODAY, today: [dueToday], overdue: [overdue3], critical: [dueTomorrowCritical], pendingResponses: [waiting],
    upcomingDeadlines: [], weeklyReportReminder: { due: false, weekStart: '2026-12-14', weekEnd: '2026-12-20', lastWeeklyReportAt: null },
    limitedObservationCoverage: [], ...extra,
  };
}

async function renderScreen() {
  await render(<QueryClientProvider client={queryClient}><TodayScreen /></QueryClientProvider>);
  await screen.findByTestId('stat-OVERDUE');
}

async function pullToRefresh() {
  const scroll = screen.getByTestId('dashboard');
  await act(async () => { await scroll.props.refreshControl.props.onRefresh(); });
}

describe('Dashboard', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    queryClient.clear();
    queryClient.setDefaultOptions({ queries: { retry: false, staleTime: 0, gcTime: Infinity } });
    getDashboard.mockResolvedValue(dashboard());
    getBriefing.mockResolvedValue(briefing());
  });

  it.each([['TODAY'], ['OVERDUE'], ['CRITICAL'], ['WAITING']])('opens the follow-up list filtered by %s', async (view) => {
    await renderScreen();
    await fireEvent.press(screen.getByTestId(`stat-${view}`));
    expect(router.navigate).toHaveBeenCalledWith({ pathname: '/follow-ups', params: { view, at: expect.any(String) } });
  });

  it('shows the counts on accessible buttons', async () => {
    getDashboard.mockResolvedValue(dashboard({ overdue: 3 }));
    await renderScreen();
    expect(screen.getByTestId('stat-OVERDUE')).toHaveTextContent('3', { exact: false });
    expect(screen.getByRole('button', { name: 'Gecikmiş: 3' })).toBeTruthy();
  });

  it('lists critical items first and labels deadlines in words', async () => {
    await renderScreen();
    const ids = screen.getAllByTestId(/^follow-up-/).map((n) => n.props.testID);
    expect(ids.slice(0, 3)).toEqual(['follow-up-c1', 'follow-up-o3', 'follow-up-t1']);
    expect(screen.getByTestId('due-o3')).toHaveTextContent('3 gündür gecikmiş');
    expect(screen.getByTestId('due-t1')).toHaveTextContent('Bugün tamamlanmalı');
    expect(screen.getByTestId('due-c1')).toHaveTextContent('Yarın tamamlanmalı');
  });

  it('opens the detail screen from the briefing', async () => {
    await renderScreen();
    await fireEvent.press(screen.getByTestId('follow-up-o3'));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/follow-up/[id]', params: { id: 'o3' } });
  });

  it('really refetches on pull-to-refresh and shows the last update time', async () => {
    await renderScreen();
    expect(screen.getByTestId('dashboard-updated')).toHaveTextContent(/Son güncelleme \d\d:\d\d/);
    const fresh: FollowUp = followUp({ id: 'n1', title: 'Yeni gecikmiş iş', dueDate: '2026-12-15', overdue: true });
    getDashboard.mockResolvedValue(dashboard({ overdue: 2 }));
    getBriefing.mockResolvedValue(briefing({ overdue: [overdue3, fresh] }));
    await pullToRefresh();
    expect(getDashboard).toHaveBeenCalledTimes(2);
    expect(getBriefing).toHaveBeenCalledTimes(2);
    await waitFor(() => expect(screen.getByTestId('follow-up-n1')).toBeTruthy());
    expect(screen.getByTestId('stat-OVERDUE')).toHaveTextContent('2', { exact: false });
  });

  it('keeps the last data and shows a clear message when refresh fails', async () => {
    await renderScreen();
    getDashboard.mockRejectedValue(new ApiError(503, { code: 'service-unavailable' }));
    await pullToRefresh();
    expect(await screen.findByText(/Yenilenemedi\./)).toBeTruthy();
    expect(screen.getByTestId('stat-OVERDUE')).toBeTruthy();

    getDashboard.mockResolvedValue(dashboard());
    await pullToRefresh();
    await waitFor(() => expect(screen.queryByText(/Yenilenemedi\./)).toBeNull());
  });
});
