import { useState } from 'react';

import { newIdempotencyKey } from '../api/client';

/** One key per form instance, so a retried submit after a timeout does not create duplicates. */
export function useIdempotencyKey(): string {
  const [key] = useState(newIdempotencyKey);
  return key;
}
