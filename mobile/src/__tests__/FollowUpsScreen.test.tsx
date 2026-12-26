import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { StyleSheet } from 'react-native';

import i18n from '../i18n';
import FollowUpsScreen from '../app/(app)/(tabs)/follow-ups';
import { followUpApi } from '../api/endpoints';
import type { FollowUp, FollowUpView } from '../api/types';
import { followUp } from '../test-utils/fixtures';

let mockParams: { view?: string; at?: string } = {};
jest.mock('expo-router', () => ({
  router: { push: jest.fn(), setParams: jest.fn() },
  useLocalSearchParams: () => mockParams,
}));
jest.mock('../api/endpoints', () => ({ followUpApi: { search: jest.fn() } }));

const search = followUpApi.search as jest.Mock;

const done = followUp({ id: 'd', status: 'COMPLETED' });
const OPEN = [followUp({ id: 'a' }), followUp({ id: 'b' }), followUp({ id: 'c', dueDate: '2026-12-01', overdue: true })];
const BY_VIEW: Partial<Record<FollowUpView, FollowUp[]>> = {
  ALL: [...OPEN, done],
  OPEN,
  OVERDUE: [followUp({ id: 'c', dueDate: '2026-12-01', overdue: true })],
  CRITICAL: [followUp({ id: 'k', priority: 'CRITICAL' })],
  COMPLETED: [done],
};
const ORDER: FollowUpView[] = ['ALL', 'OPEN', 'TODAY', 'OVERDUE', 'UPCOMING', 'CRITICAL', 'WAITING', 'COMPLETED'];

async function renderScreen() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  const view = await render(<QueryClientProvider client={client}><FollowUpsScreen /></QueryClientProvider>);
  const rerender = () => view.rerender(<QueryClientProvider client={client}><FollowUpsScreen /></QueryClientProvider>);
  return { ...view, rerender };
}
type Node = { props: Record<string, unknown>; children?: (Node | string)[] | null };
function findNodes(tree: unknown, match: (n: Node) => boolean): Node[] {
  const out: Node[] = [];
  const visit = (n: unknown) => {
    if (Array.isArray(n)) {
      n.forEach(visit);
    } else if (n && typeof n === 'object' && 'props' in n) {
      const node = n as Node;
      if (match(node)) {
        out.push(node);
      }
      (node.children ?? []).forEach(visit);
    }
  };
  visit(tree);
  return out;
}
const selected = (v: FollowUpView) => screen.getByTestId(`view-${v}`).props.accessibilityState?.selected;

describe('Follow-up list filters', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockParams = {};
    search.mockImplementation(async ({ view }: { view: FollowUpView }) => {
      const items = BY_VIEW[view] ?? [];
      return { items, page: 0, size: 100, totalItems: items.length, totalPages: 1 };
    });
  });

  afterEach(async () => {
    await i18n.changeLanguage('tr');
  });

  it('opens on "Tümü" when entered from the tab bar', async () => {
    await renderScreen();
    await screen.findByTestId('follow-up-d');
    expect(search).toHaveBeenCalledWith({ view: 'ALL', size: 100 });
    expect(selected('ALL')).toBe(true);
    expect(screen.queryByTestId('follow-up-filter')).toBeNull();
  });

  it('shows the filters in the required order', async () => {
    await renderScreen();
    const chips = screen.getAllByTestId(/^view-/).map((c) => c.props.testID.replace('view-', ''));
    expect(chips).toEqual(ORDER);
    const labels = ['Tümü', 'Açık', 'Bugün', 'Gecikmiş', 'Yaklaşan', 'Kritik', 'Bekleyen', 'Tamamlanan'];
    ORDER.forEach((v, i) => expect(screen.getByTestId(`view-${v}`)).toHaveTextContent(labels[i]));
  });

  it('wraps the filters onto new rows instead of scrolling sideways', async () => {
    await renderScreen();
    const filters = screen.getByTestId('follow-up-filters');
    expect(StyleSheet.flatten(filters.props.style)).toMatchObject({ flexDirection: 'row', flexWrap: 'wrap' });
    const tree = screen.toJSON();
    expect(findNodes(tree, (n) => n.props.horizontal === true)).toHaveLength(0);
    // Labels are never cut off: no line limit on any filter label.
    const filterTree = findNodes(tree, (n) => n.props.testID === 'follow-up-filters');
    expect(filterTree).toHaveLength(1);
    expect(findNodes(filterTree[0], (n) => n.props.numberOfLines != null)).toHaveLength(0);
  });

  it('applies the view a dashboard card asked for and shows the same count as the list', async () => {
    mockParams = { view: 'OVERDUE', at: '1' };
    await renderScreen();
    await screen.findByTestId('follow-up-c');
    expect(search).toHaveBeenCalledWith({ view: 'OVERDUE', size: 100 });
    expect(selected('OVERDUE')).toBe(true);
    expect(screen.queryByTestId('follow-up-a')).toBeNull();
    expect(screen.getByTestId('follow-up-filter')).toHaveTextContent('Gecikmiş · 1 kayıt');
  });

  it.each(['CRITICAL', 'TODAY', 'OVERDUE', 'WAITING'] as const)('selects %s from its dashboard card', async (v) => {
    mockParams = { view: v, at: '1' };
    await renderScreen();
    await waitFor(() => expect(search).toHaveBeenCalledWith({ view: v, size: 100 }));
    expect(selected(v)).toBe(true);
  });

  it('has no separate clear button; "Tümü" resets the filter', async () => {
    mockParams = { view: 'OVERDUE', at: '1' };
    await renderScreen();
    await screen.findByTestId('follow-up-c');
    expect(screen.queryByTestId('follow-up-clear-filter')).toBeNull();
    expect(screen.queryByText(/Filtreyi kaldır/)).toBeNull();
    await fireEvent.press(screen.getByTestId('view-ALL'));
    await screen.findByTestId('follow-up-d');
    expect(selected('ALL')).toBe(true);
    expect(screen.queryByTestId('follow-up-filter')).toBeNull();
  });

  it('keeps the chosen filter when coming back from a task detail', async () => {
    const { rerender } = await renderScreen();
    await fireEvent.press(screen.getByTestId('view-CRITICAL'));
    await screen.findByTestId('follow-up-k');
    await fireEvent.press(screen.getByTestId('follow-up-k'));
    // Back from the detail: the tab re-renders with unchanged params.
    await rerender();
    expect(selected('CRITICAL')).toBe(true);
    expect(screen.getByTestId('follow-up-k')).toBeTruthy();
  });

  it('follows a later card tap, also a repeated tap on the same card', async () => {
    mockParams = { view: 'OVERDUE', at: '1' };
    const { rerender } = await renderScreen();
    await screen.findByTestId('follow-up-c');
    await fireEvent.press(screen.getByTestId('view-COMPLETED'));
    await screen.findByTestId('follow-up-d');
    mockParams = { view: 'OVERDUE', at: '2' };
    await rerender();
    await waitFor(() => expect(selected('OVERDUE')).toBe(true));
    expect(screen.getByTestId('follow-up-filter')).toHaveTextContent('Gecikmiş · 1 kayıt');
  });

  it('returns to "Tümü" when the tab bar is tapped again', async () => {
    mockParams = { view: 'CRITICAL', at: '1' };
    const { rerender } = await renderScreen();
    await screen.findByTestId('follow-up-k');
    mockParams = { view: 'ALL', at: '2' };
    await rerender();
    await waitFor(() => expect(selected('ALL')).toBe(true));
    await screen.findByTestId('follow-up-d');
  });

  it('ignores an unknown view parameter', async () => {
    mockParams = { view: 'DROP TABLE' };
    await renderScreen();
    await screen.findByTestId('follow-up-a');
    expect(search).toHaveBeenCalledWith({ view: 'ALL', size: 100 });
  });

  it('uses English labels in English', async () => {
    await i18n.changeLanguage('en');
    mockParams = { view: 'OVERDUE', at: '1' };
    await renderScreen();
    await screen.findByTestId('follow-up-c');
    expect(screen.getByText('All')).toBeTruthy();
    expect(screen.getByTestId('follow-up-filter')).toHaveTextContent('Overdue · 1 items');
  });
});
