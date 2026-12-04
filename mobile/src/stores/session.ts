import { create } from 'zustand';

import type { UserResponse } from '../api/types';

export type SessionStatus = 'loading' | 'signedOut' | 'signedIn';

interface SessionState {
  status: SessionStatus;
  user: UserResponse | null;
  /** Access token kept in memory only; never persisted. */
  accessToken: string | null;
  setSignedIn: (accessToken: string, user: UserResponse) => void;
  setAccessToken: (accessToken: string) => void;
  setSignedOut: () => void;
}

export const useSession = create<SessionState>((set) => ({
  status: 'loading',
  user: null,
  accessToken: null,
  setSignedIn: (accessToken, user) => set({ status: 'signedIn', accessToken, user }),
  setAccessToken: (accessToken) => set({ accessToken }),
  setSignedOut: () => set({ status: 'signedOut', accessToken: null, user: null }),
}));
