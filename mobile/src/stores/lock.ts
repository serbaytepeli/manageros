import { create } from 'zustand';

interface LockState {
  /** True while the biometric/passcode gate must be shown. */
  locked: boolean;
  /** Timestamp when the app moved to background, used for the grace period. */
  backgroundedAt: number | null;
  lock: () => void;
  unlock: () => void;
  markBackgrounded: (at: number) => void;
}

export const LOCK_GRACE_MS = 60_000;

export const useLock = create<LockState>((set) => ({
  locked: true,
  backgroundedAt: null,
  lock: () => set({ locked: true }),
  unlock: () => set({ locked: false, backgroundedAt: null }),
  markBackgrounded: (at) => set({ backgroundedAt: at }),
}));

/** Decides whether returning to the foreground should re-lock the app. */
export function shouldRelock(backgroundedAt: number | null, now: number, graceMs = LOCK_GRACE_MS): boolean {
  return backgroundedAt !== null && now - backgroundedAt >= graceMs;
}
