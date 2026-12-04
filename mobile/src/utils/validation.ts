import { z } from 'zod';

import { isValidISODate } from './date';

// Messages are i18n keys resolved by the form components.
export const requiredText = (max: number) => z.string().trim().min(1, 'common.required').max(max);
export const optionalText = (max: number) => z.string().max(max).optional().nullable();
export const requiredDate = z.string().refine(isValidISODate, 'YYYY-MM-DD');
export const optionalDate = z.string().optional().nullable().refine((v) => !v || isValidISODate(v), 'YYYY-MM-DD');

export const loginSchema = z.object({
  email: z.string().trim().email('auth.invalidEmail'),
  password: z.string().min(1, 'common.required'),
});

export const registerSchema = z.object({
  displayName: requiredText(120),
  email: z.string().trim().email('auth.invalidEmail'),
  password: z.string().min(10, 'auth.passwordTooShort').max(128),
});
