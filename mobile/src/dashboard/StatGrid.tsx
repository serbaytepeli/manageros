import { Pressable, StyleSheet, Text, useWindowDimensions, View } from 'react-native';

import { radius, spacing, usePalette } from '../theme';

/*
 * Dashboard metric cards.
 *
 * Root cause of the clipped numbers (iOS): the value used the shared `Body` text, which fixes `lineHeight: 21`,
 * and only overrode `fontSize: 24` (bold). iOS lays text out in a line box exactly `lineHeight` tall, so a 24 pt
 * glyph whose ascent plus descent is about 29 pt did not fit and its top was cut off. Digits with a flat top at
 * cap height (5, 2, 7) showed it most. The value now has its own style whose line height is derived from its font
 * size. React Native scales `lineHeight` together with `fontSize` under Dynamic Type, so the ratio holds at every
 * accessibility size without disabling font scaling.
 *
 * Root cause of "Yanıt / bekleniyo / r": the cards were `flex: 1; minWidth: 96` in a wrapping row, with 15 pt
 * labels and 12 pt padding, so a card could leave as little as ~72–90 pt for text depending on screen width.
 * The single word "bekleniyor" needs roughly 75–85 pt at 15 pt and grows with Larger Text. Nothing guaranteed
 * that the longest word fits, so on narrower screens or larger text sizes the text engine had to break inside the
 * word. The column count is now chosen from the space available and the user's font scale, so the longest word
 * of every label always fits on one line.
 */

export const METRIC_FONT_SIZE = 26;
/** About 1.25 × the font size, enough for ascent and descent of the system font at any weight. */
export const METRIC_LINE_HEIGHT = 32;
export const LABEL_FONT_SIZE = 13;
export const LABEL_LINE_HEIGHT = 18;
const CARD_PADDING = spacing.md;
const GAP = spacing.sm;
/**
 * Conservative average glyph width of the system font as a fraction of the font size. Real Turkish and
 * English lower-case text in SF Pro and Roboto averages about 0.5–0.55; 0.62 leaves headroom for wide letters.
 */
const GLYPH_WIDTH = 0.62;

/** Width needed by the longest single word of any label (and by the value) at the user's font scale. */
export function minCardWidth(labels: string[], values: number[], fontScale: number): number {
  const longestWord = Math.max(1, ...labels.flatMap((l) => l.split(/\s+/)).map((w) => w.length));
  const longestValue = Math.max(1, ...values.map((v) => String(v).length));
  const labelWidth = longestWord * GLYPH_WIDTH * LABEL_FONT_SIZE * fontScale;
  const valueWidth = longestValue * GLYPH_WIDTH * METRIC_FONT_SIZE * fontScale;
  return Math.ceil(Math.max(labelWidth, valueWidth) + CARD_PADDING * 2 + StyleSheet.hairlineWidth * 2);
}

/**
 * Four columns when each card still has room for its longest word, otherwise a 2 × 2 grid, and one column at
 * very large accessibility text sizes. Text is never forced into less space than it needs.
 */
export function statColumns(availableWidth: number, labels: string[], values: number[], fontScale: number): 1 | 2 | 4 {
  const needed = minCardWidth(labels, values, fontScale);
  for (const columns of [4, 2] as const) {
    const width = (availableWidth - GAP * (columns - 1)) / columns;
    if (width >= needed) {
      return columns;
    }
  }
  return 1;
}

export interface StatItem {
  key: string;
  label: string;
  value: number;
  tone?: 'danger' | 'warning';
  onPress?: () => void;
}

/** A grid of equally sized metric cards; every card in a row gets the row's tallest height. */
export function StatGrid({ items, horizontalInset, testID }: { items: StatItem[]; horizontalInset: number; testID?: string }) {
  const p = usePalette();
  const { width, fontScale } = useWindowDimensions();
  const available = Math.max(0, width - horizontalInset);
  const columns = statColumns(available, items.map((i) => i.label), items.map((i) => i.value), fontScale);
  const cardWidth = Math.floor((available - GAP * (columns - 1)) / columns);

  return (
    <View style={styles.grid} testID={testID} accessibilityRole="none">
      {items.map((item) => {
        const color = item.tone && item.value > 0 ? p[item.tone] : p.text;
        const content = (
          <>
            <Text style={[styles.value, { color }]} numberOfLines={1} testID={`stat-value-${item.key}`}>
              {String(item.value)}
            </Text>
            <Text style={[styles.label, { color: p.textMuted }]} testID={`stat-label-${item.key}`}>{item.label}</Text>
          </>
        );
        const box = [styles.card, { width: cardWidth, borderColor: p.border, backgroundColor: p.surface }];
        if (!item.onPress) {
          return <View key={item.key} style={box} testID={`stat-${item.key}`}>{content}</View>;
        }
        return (
          <Pressable
            key={item.key}
            testID={`stat-${item.key}`}
            accessibilityRole="button"
            accessibilityLabel={`${item.label}: ${item.value}`}
            onPress={item.onPress}
            style={({ pressed }) => [...box, { opacity: pressed ? 0.7 : 1 }]}
          >
            {content}
          </Pressable>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: GAP, alignItems: 'stretch' },
  card: {
    padding: CARD_PADDING, gap: spacing.xs, borderWidth: StyleSheet.hairlineWidth, borderRadius: radius.lg,
    justifyContent: 'flex-start',
  },
  value: {
    fontSize: METRIC_FONT_SIZE, lineHeight: METRIC_LINE_HEIGHT, fontWeight: '700', fontVariant: ['tabular-nums'],
    // Android adds extra top padding to text by default; with an explicit line height it is not needed and
    // would make the cards taller on Android than on iOS.
    includeFontPadding: false,
  },
  label: { fontSize: LABEL_FONT_SIZE, lineHeight: LABEL_LINE_HEIGHT },
});
