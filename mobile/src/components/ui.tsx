import { ComponentRef, ReactNode, Ref } from 'react';
import {
  ActivityIndicator, Pressable, RefreshControl, ScrollView, StyleSheet, Switch, Text, TextInput, TextInputProps, View,
  ViewStyle,
} from 'react-native';
import { useTranslation } from 'react-i18next';

import { errorKey } from '../api/errors';
import { openChatGptUsage } from '../settings/chatgpt';
import { Palette, radius, spacing, usePalette } from '../theme';

export function Screen({ children, refreshing, onRefresh, padded = true, testID }: {
  children: ReactNode; refreshing?: boolean; onRefresh?: () => void; padded?: boolean; testID?: string;
}) {
  const p = usePalette();
  return (
    <ScrollView
      testID={testID}
      style={{ flex: 1, backgroundColor: p.background }}
      contentContainerStyle={padded ? { padding: spacing.lg, gap: spacing.md, paddingBottom: spacing.xl * 2 } : undefined}
      keyboardShouldPersistTaps="handled"
      refreshControl={onRefresh ? <RefreshControl refreshing={!!refreshing} onRefresh={onRefresh} /> : undefined}
    >
      {children}
    </ScrollView>
  );
}

export function Card({ children, style, onPress, testID }: { children: ReactNode; style?: ViewStyle; onPress?: () => void; testID?: string }) {
  const p = usePalette();
  const base = [styles.card, { backgroundColor: p.surface, borderColor: p.border }, style];
  if (onPress) {
    return (
      <Pressable testID={testID} accessibilityRole="button" onPress={onPress} style={({ pressed }) => [...base, pressed && { opacity: 0.7 }]}>
        {children}
      </Pressable>
    );
  }
  return <View testID={testID} style={base}>{children}</View>;
}

export function Title({ children }: { children: ReactNode }) {
  const p = usePalette();
  return <Text accessibilityRole="header" style={[styles.title, { color: p.text }]}>{children}</Text>;
}

export function SectionTitle({ children, right }: { children: ReactNode; right?: ReactNode }) {
  const p = usePalette();
  return (
    <View style={styles.row}>
      <Text accessibilityRole="header" style={[styles.section, { color: p.text, flex: 1 }]}>{children}</Text>
      {right}
    </View>
  );
}

export function Body({ children, muted, style, numberOfLines, selectable, testID }: {
  children: ReactNode; muted?: boolean; style?: object; numberOfLines?: number; selectable?: boolean; testID?: string;
}) {
  const p = usePalette();
  return <Text testID={testID} selectable={selectable} numberOfLines={numberOfLines} style={[styles.body, { color: muted ? p.textMuted : p.text }, style]}>{children}</Text>;
}

type ButtonVariant = 'primary' | 'secondary' | 'danger' | 'ghost';

export function Button({ label, onPress, variant = 'primary', disabled, loading, testID, compact }: {
  label: string; onPress: () => void; variant?: ButtonVariant; disabled?: boolean; loading?: boolean; testID?: string; compact?: boolean;
}) {
  const p = usePalette();
  const colors = buttonColors(p, variant);
  const inactive = disabled || loading;
  return (
    <Pressable
      testID={testID}
      accessibilityRole="button"
      accessibilityState={{ disabled: !!inactive, busy: !!loading }}
      disabled={inactive}
      onPress={onPress}
      style={({ pressed }) => [
        styles.button, compact && styles.buttonCompact,
        { backgroundColor: colors.bg, borderColor: colors.border, opacity: inactive ? 0.5 : pressed ? 0.8 : 1 },
      ]}
    >
      {loading ? <ActivityIndicator color={colors.fg} /> : <Text style={[styles.buttonText, { color: colors.fg }]}>{label}</Text>}
    </Pressable>
  );
}

function buttonColors(p: Palette, v: ButtonVariant) {
  switch (v) {
    case 'primary': return { bg: p.primary, fg: p.onPrimary, border: p.primary };
    case 'danger': return { bg: 'transparent', fg: p.danger, border: p.danger };
    case 'ghost': return { bg: 'transparent', fg: p.primary, border: 'transparent' };
    default: return { bg: p.surface, fg: p.text, border: p.border };
  }
}

export function Field({ label, error, hint, inputRef, ...props }: TextInputProps & {
  label: string; error?: string; hint?: string; inputRef?: Ref<ComponentRef<typeof TextInput>>;
}) {
  const p = usePalette();
  return (
    <View style={{ gap: spacing.xs }}>
      <Text style={[styles.label, { color: p.textMuted }]}>{label}</Text>
      <TextInput
        ref={inputRef}
        accessibilityLabel={label}
        placeholderTextColor={p.textMuted}
        {...props}
        style={[
          styles.input,
          { color: p.text, backgroundColor: p.surface, borderColor: error ? p.danger : p.border },
          props.multiline && { minHeight: 96, textAlignVertical: 'top' },
        ]}
      />
      {error ? <Text style={{ color: p.danger, fontSize: 13 }}>{error}</Text> : hint ? <Text style={{ color: p.textMuted, fontSize: 12 }}>{hint}</Text> : null}
    </View>
  );
}

export function Chip({ label, selected, onPress, tone, testID }: {
  label: string; selected?: boolean; onPress?: () => void; tone?: 'danger' | 'warning' | 'success' | 'info'; testID?: string;
}) {
  const p = usePalette();
  const accent = tone ? p[tone] : p.primary;
  return (
    <Pressable
      testID={testID}
      accessibilityRole={onPress ? 'button' : 'text'}
      accessibilityState={{ selected: !!selected }}
      disabled={!onPress}
      onPress={onPress}
      style={[styles.chip, { borderColor: selected || tone ? accent : p.border, backgroundColor: selected ? accent : 'transparent' }]}
    >
      <Text style={{ color: selected ? p.onPrimary : tone ? accent : p.text, fontSize: 13 }}>{label}</Text>
    </Pressable>
  );
}

/** Single-choice selector rendered as wrapping chips. */
export function Choice<T extends string>({ label, options, value, onChange, labelFor, allowEmpty, testID }: {
  label: string; options: readonly T[]; value: T | null | undefined; onChange: (v: T | null) => void;
  labelFor: (v: T) => string; allowEmpty?: boolean; testID?: string;
}) {
  const p = usePalette();
  return (
    <View style={{ gap: spacing.xs }} testID={testID}>
      <Text style={[styles.label, { color: p.textMuted }]}>{label}</Text>
      <View style={styles.wrap}>
        {options.map((o) => (
          <Chip key={o} label={labelFor(o)} selected={value === o} onPress={() => onChange(allowEmpty && value === o ? null : o)}
            testID={testID ? `${testID}-${o}` : undefined} />
        ))}
      </View>
    </View>
  );
}

export function MultiChoice<T extends string>({ label, options, values, onChange, labelFor }: {
  label: string; options: readonly T[]; values: T[]; onChange: (v: T[]) => void; labelFor: (v: T) => string;
}) {
  const p = usePalette();
  return (
    <View style={{ gap: spacing.xs }}>
      <Text style={[styles.label, { color: p.textMuted }]}>{label}</Text>
      <View style={styles.wrap}>
        {options.map((o) => (
          <Chip key={o} label={labelFor(o)} selected={values.includes(o)}
            onPress={() => onChange(values.includes(o) ? values.filter((x) => x !== o) : [...values, o])} />
        ))}
      </View>
    </View>
  );
}

export function Toggle({ label, value, onChange, testID }: { label: string; value: boolean; onChange: (v: boolean) => void; testID?: string }) {
  const p = usePalette();
  return (
    <View style={styles.row}>
      <Text style={[styles.body, { color: p.text, flex: 1 }]}>{label}</Text>
      <Switch testID={testID} accessibilityLabel={label} value={value} onValueChange={onChange} />
    </View>
  );
}

export function Loading() {
  const { t } = useTranslation();
  const p = usePalette();
  return (
    <View style={[styles.center, { backgroundColor: p.background }]} accessibilityLabel={t('common.loading')}>
      <ActivityIndicator />
    </View>
  );
}

export function ErrorView({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const { t } = useTranslation();
  const p = usePalette();
  return (
    <View style={[styles.center, { backgroundColor: p.background, gap: spacing.md }]}>
      <Text style={{ color: p.danger, textAlign: 'center' }}>{t(errorKey(error), { defaultValue: t('errors.unknown') })}</Text>
      {onRetry ? <Button label={t('common.retry')} onPress={onRetry} variant="secondary" /> : null}
    </View>
  );
}

export function InlineError({ error }: { error: unknown }) {
  const { t } = useTranslation();
  const p = usePalette();
  if (!error) {
    return null;
  }
  const key = errorKey(error);
  const message = (
    <Text accessibilityRole="alert" style={{ color: p.danger }}>
      {t(key, { defaultValue: t('errors.unknown') })}
    </Text>
  );
  if (key !== 'errors.chatgpt-usage-limit') {
    return message;
  }
  // ChatGPT plan limit: "Manage usage" (ChatGPT settings → Usage) is the primary action.
  return (
    <View style={{ gap: 8 }}>
      {message}
      <Button label={t('chatgpt.manageUsage')} onPress={openChatGptUsage} testID="manage-usage" />
    </View>
  );
}

export function Notice({ children, tone = 'info', testID }: { children: ReactNode; tone?: 'info' | 'warning' | 'danger' | 'success'; testID?: string }) {
  const p = usePalette();
  return (
    <View testID={testID} style={[styles.notice, { borderColor: p[tone], backgroundColor: p.surfaceAlt }]}>
      <Text style={{ color: p.text, fontSize: 14 }}>{children}</Text>
    </View>
  );
}

export function Empty({ text }: { text?: string }) {
  const { t } = useTranslation();
  return <Body muted>{text ?? t('common.empty')}</Body>;
}

export function Row({ children, style }: { children: ReactNode; style?: ViewStyle }) {
  return <View style={[styles.row, { gap: spacing.sm }, style]}>{children}</View>;
}

export function Wrap({ children }: { children: ReactNode }) {
  return <View style={styles.wrap}>{children}</View>;
}

const styles = StyleSheet.create({
  card: { borderWidth: StyleSheet.hairlineWidth, borderRadius: radius.lg, padding: spacing.lg, gap: spacing.sm },
  title: { fontSize: 26, fontWeight: '700' },
  section: { fontSize: 18, fontWeight: '600', marginTop: spacing.sm },
  body: { fontSize: 15, lineHeight: 21 },
  label: { fontSize: 13, fontWeight: '500' },
  input: { borderWidth: 1, borderRadius: radius.md, paddingHorizontal: spacing.md, paddingVertical: 10, fontSize: 16 },
  button: { borderWidth: 1, borderRadius: radius.md, paddingVertical: 12, paddingHorizontal: spacing.lg, alignItems: 'center', justifyContent: 'center', minHeight: 46 },
  buttonCompact: { paddingVertical: 6, minHeight: 34, paddingHorizontal: spacing.md },
  buttonText: { fontSize: 16, fontWeight: '600' },
  chip: { borderWidth: 1, borderRadius: 999, paddingHorizontal: 12, paddingVertical: 6 },
  wrap: { flexDirection: 'row', flexWrap: 'wrap', gap: spacing.sm },
  row: { flexDirection: 'row', alignItems: 'center' },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: spacing.xl },
  notice: { borderLeftWidth: 4, borderRadius: radius.sm, padding: spacing.md },
});
