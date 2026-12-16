import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import '../i18n';
import FollowUpsScreen from '../app/(app)/(tabs)/follow-ups';
import { followUpApi } from '../api/endpoints';
import type { FollowUp, FollowUpView } from '../api/types';
import { followUp } from '../test-utils/fixtures';

let mockParams: { view?: string } = {};
jest.mock('expo-router', () => ({
  router: { push: jest.fn(), setParams: jest.fn((p: { view?: string }) => { mockParams = { ...mockParams, ...p }; }) },
  useLocalSearchParams: () => mockParams,
}));
jest.mock('../api/endpoints', () => ({ followUpApi: { search: jest.fn() } }));

const { router } = jest.requireMock('expo-router');
const search = followUpApi.search as jest.Mock;

const BY_VIEW: Partial<Record<FollowUpView, FollowUp[]>> = {
  OPEN: [followUp({ id: 'a' }), followUp({ id: 'b' }), followUp({ id: 'c', dueDate: '2026-12-01', overdue: true })],
  OVERDUE: [followUp({ id: 'c', dueDate: '2026-12-01', overdue: true })],
};

async function renderScreen() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  const view = await render(<QueryClientProvider client={client}><FollowUpsScreen /></QueryClientProvider>);
  return { ...view, client };
}

describe('Follow-up list filters', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockParams = {};
    search.mockImplementation(async ({ view }: { view: FollowUpView }) => {
      const items = BY_VIEW[view] ?? [];
      return { items, page: 0, size: 100, totalItems: items.length, totalPages: 1 };
    });
  });

  it('applies the view a dashboard card asked for and shows the same count as the list', async () => {
    mockParams = { view: 'OVERDUE' };
    await renderScreen();
    await screen.findByTestId('follow-up-c');
    expect(search).toHaveBeenCalledWith({ view: 'OVERDUE', size: 100 });
    expect(screen.queryByTestId('follow-up-a')).toBeNull();
    expect(screen.getByTestId('follow-up-filter')).toHaveTextContent('Gecikmiş · 1 kayıt');
  });

  it('removes the filter with one tap', async () => {
    mockParams = { view: 'OVERDUE' };
    await renderScreen();
    await screen.findByTestId('follow-up-c');
    await fireEvent.press(screen.getByTestId('follow-up-clear-filter'));
    expect(router.setParams).toHaveBeenCalledWith({ view: undefined });
    await waitFor(() => expect(screen.getByTestId('follow-up-a')).toBeTruthy());
    expect(screen.queryByTestId('follow-up-filter')).toBeNull();
  });

  it('follows a later card tap while the tab stays mounted', async () => {
    const { rerender, client } = await renderScreen();
    await screen.findByTestId('follow-up-a');
    expect(screen.queryByTestId('follow-up-filter')).toBeNull();
    mockParams = { view: 'OVERDUE' };
    await rerender(<QueryClientProvider client={client}><FollowUpsScreen /></QueryClientProvider>);
    await waitFor(() => expect(screen.getByTestId('follow-up-filter')).toHaveTextContent('Gecikmiş · 1 kayıt'));
    expect(screen.queryByTestId('follow-up-a')).toBeNull();
  });

  it('ignores an unknown view parameter', async () => {
    mockParams = { view: 'DROP TABLE' };
    await renderScreen();
    await screen.findByTestId('follow-up-a');
    expect(search).toHaveBeenCalledWith({ view: 'OPEN', size: 100 });
  });
});
