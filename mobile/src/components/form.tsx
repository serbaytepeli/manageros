import { Control, Controller, FieldPath, FieldValues } from 'react-hook-form';
import { TextInputProps, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import type { TeamMember } from '../api/types';
import { addDays, today } from '../utils/date';
import { Body, Chip, Field, Wrap } from './ui';

type FieldProps<T extends FieldValues> = {
  control: Control<T>;
  name: FieldPath<T>;
  label: string;
  hint?: string;
} & Omit<TextInputProps, 'value' | 'onChangeText'>;

/** Text input bound to react-hook-form; empty strings are stored as-is and normalized on submit. */
export function FormField<T extends FieldValues>({ control, name, label, hint, ...rest }: FieldProps<T>) {
  const { t } = useTranslation();
  return (
    <Controller
      control={control}
      name={name}
      render={({ field, fieldState }) => (
        <Field
          label={label}
          hint={hint}
          value={(field.value as string | null | undefined) ?? ''}
          onChangeText={field.onChange}
          onBlur={field.onBlur}
          error={fieldState.error?.message ? t(fieldState.error.message, { defaultValue: fieldState.error.message }) : undefined}
          {...rest}
        />
      )}
    />
  );
}

/** Date input (yyyy-MM-dd) with quick-pick chips. */
export function DateField<T extends FieldValues>({ control, name, label, quick = true }: {
  control: Control<T>; name: FieldPath<T>; label: string; quick?: boolean;
}) {
  const { t } = useTranslation();
  return (
    <Controller
      control={control}
      name={name}
      render={({ field, fieldState }) => (
        <View style={{ gap: 6 }}>
          <Field
            label={label}
            placeholder="YYYY-MM-DD"
            autoCapitalize="none"
            keyboardType="numbers-and-punctuation"
            value={(field.value as string | null | undefined) ?? ''}
            onChangeText={field.onChange}
            error={fieldState.error?.message ? t(fieldState.error.message, { defaultValue: fieldState.error.message }) : undefined}
          />
          {quick ? (
            <Wrap>
              <Chip label={t('common.today')} onPress={() => field.onChange(today())} />
              <Chip label="+1" onPress={() => field.onChange(addDays(today(), 1))} />
              <Chip label="+7" onPress={() => field.onChange(addDays(today(), 7))} />
              <Chip label="—" onPress={() => field.onChange('')} />
            </Wrap>
          ) : null}
        </View>
      )}
    />
  );
}

export function MemberPicker({ members, value, onChange, label, allowEmpty }: {
  members: TeamMember[]; value: string | null | undefined; onChange: (id: string | null) => void; label: string; allowEmpty?: boolean;
}) {
  return (
    <View style={{ gap: 6 }}>
      <Body muted>{label}</Body>
      <Wrap>
        {members.map((m) => (
          <Chip
            key={m.id}
            testID={`member-${m.id}`}
            label={m.displayName || m.fullName}
            selected={value === m.id}
            onPress={() => onChange(allowEmpty && value === m.id ? null : m.id)}
          />
        ))}
      </Wrap>
    </View>
  );
}

/** Converts blank strings to null so optional API fields are omitted cleanly. */
export function blankToNull<T extends Record<string, unknown>>(values: T): T {
  const out: Record<string, unknown> = {};
  for (const [k, v] of Object.entries(values)) {
    out[k] = typeof v === 'string' && v.trim() === '' ? null : typeof v === 'string' ? v.trim() : v;
  }
  return out as T;
}
