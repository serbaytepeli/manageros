import { render, screen } from '@testing-library/react-native';
import { StyleSheet } from 'react-native';

import i18n from '../i18n';
import { METRIC_FONT_SIZE, METRIC_LINE_HEIGHT, minCardWidth, StatGrid, statColumns } from '../dashboard/StatGrid';

let mockWindow = { width: 390, height: 844, scale: 3, fontScale: 1 };
jest.mock('react-native/Libraries/Utilities/useWindowDimensions', () => ({
  __esModule: true,
  default: () => mockWindow,
}));

const SCREEN_INSET = 48;
const VALUES = [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 25, 99, 100];

function labels(lng: 'tr' | 'en') {
  const t = i18n.getFixedT(lng);
  return [t('dashboard.todayFollowUps'), t('dashboard.overdue'), t('dashboard.critical'), t('dashboard.waiting')];
}

describe('dashboard metric cards', () => {
  beforeEach(() => {
    mockWindow = { width: 390, height: 844, scale: 3, fontScale: 1 };
  });

  it('gives the metric number a line box taller than its font so no digit is clipped', () => {
    expect(METRIC_LINE_HEIGHT).toBeGreaterThanOrEqual(Math.ceil(METRIC_FONT_SIZE * 1.2));
  });

  it.each(VALUES)('renders %i completely on one line with its own line height', async (value) => {
    await render(<StatGrid horizontalInset={SCREEN_INSET} items={[{ key: 'X', label: 'Gecikmiş', value }]} />);
    const text = screen.getByTestId('stat-value-X');
    expect(text).toHaveTextContent(String(value), { exact: true });
    expect(text.props.numberOfLines).toBe(1);
    const style = StyleSheet.flatten(text.props.style);
    expect(style.fontSize).toBe(METRIC_FONT_SIZE);
    expect(style.lineHeight).toBeGreaterThanOrEqual(style.fontSize * 1.2);
    expect(style.includeFontPadding).toBe(false);
  });

  it.each(['tr', 'en'] as const)('uses a 2 × 2 grid on a phone in %s so "Yanıt bekleniyor" never breaks inside a word', (lng) => {
    // iPhone 15 / 14 widths and a narrow Android phone, minus the 24 pt screen padding on each side.
    for (const width of [320, 360, 375, 390, 393, 430]) {
      expect(statColumns(width - SCREEN_INSET, labels(lng), [5, 2, 25, 100], 1)).toBe(2);
    }
  });

  it.each(['tr', 'en'] as const)('uses four columns when there is room (tablet, %s)', (lng) => {
    expect(statColumns(768 - SCREEN_INSET, labels(lng), [5, 2, 25, 100], 1)).toBe(4);
    expect(statColumns(1024 - SCREEN_INSET, labels(lng), [5, 2, 25, 100], 1)).toBe(4);
  });

  it('falls back to fewer columns as the text size grows, instead of shrinking text', () => {
    const tr = labels('tr');
    expect(statColumns(768 - SCREEN_INSET, tr, [5], 2)).toBe(2);
    expect(statColumns(390 - SCREEN_INSET, tr, [5], 3)).toBe(1);
    expect(minCardWidth(tr, [5], 2)).toBeGreaterThan(minCardWidth(tr, [5], 1));
  });

  it('every card is wide enough for the longest word of every label', () => {
    for (const lng of ['tr', 'en'] as const) {
      const ls = labels(lng);
      const available = 390 - SCREEN_INSET;
      const columns = statColumns(available, ls, [100], 1);
      const cardWidth = (available - 8 * (columns - 1)) / columns;
      expect(cardWidth).toBeGreaterThanOrEqual(minCardWidth(ls, [100], 1));
    }
  });

  it('lays the dashboard counters out as equal-width cards in a 2 × 2 grid on a phone', async () => {
    await render(
      <StatGrid horizontalInset={SCREEN_INSET} items={labels('tr').map((label, i) => ({ key: `K${i}`, label, value: [5, 2, 25, 100][i] }))} />,
    );
    const widths = [0, 1, 2, 3].map((i) => StyleSheet.flatten(screen.getByTestId(`stat-K${i}`).props.style).width);
    expect(new Set(widths).size).toBe(1);
    expect(widths[0]).toBe(Math.floor((390 - SCREEN_INSET - 8) / 2));
    expect(screen.getByTestId('stat-label-K3')).toHaveTextContent('Yanıt bekleniyor');
    expect(screen.getByTestId('stat-value-K0')).toHaveTextContent('5');
    expect(screen.getByTestId('stat-value-K1')).toHaveTextContent('2');
  });

  it('uses four columns on a wide screen', async () => {
    mockWindow = { ...mockWindow, width: 1024 };
    await render(<StatGrid horizontalInset={SCREEN_INSET} items={labels('en').map((label, i) => ({ key: `K${i}`, label, value: i }))} />);
    expect(StyleSheet.flatten(screen.getByTestId('stat-K0').props.style).width).toBe(Math.floor((1024 - SCREEN_INSET - 24) / 4));
  });

  it('keeps pressable cards accessible with the label and value', async () => {
    const onPress = jest.fn();
    await render(<StatGrid horizontalInset={SCREEN_INSET} items={[{ key: 'OVERDUE', label: 'Gecikmiş', value: 25, onPress }]} />);
    expect(screen.getByRole('button', { name: 'Gecikmiş: 25' })).toBeTruthy();
  });
});
