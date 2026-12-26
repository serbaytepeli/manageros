import { QueryClient, useQuery } from '@tanstack/react-query';

import { ApiError } from './errors';
import { agendaApi, aiApi, chatGptApi, competencyApi, preferencesApi, teamApi } from './endpoints';

/**
 * Server data is cached in memory only (no persister), so sensitive records never touch disk
 * through the query cache. Data is dropped on sign-out via queryClient.clear().
 */
export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      gcTime: 10 * 60_000,
      retry: (count, error) => !(error instanceof ApiError && error.status >= 400 && error.status < 500) && count < 2,
    },
    mutations: { retry: false },
  },
});

export const keys = {
  dashboard: ['dashboard'] as const,
  briefing: ['briefing'] as const,
  team: (status: string) => ['team', status] as const,
  member: (id: string) => ['member', id] as const,
  coverage: (id: string) => ['coverage', id] as const,
  competencies: ['competencies'] as const,
  observations: (filter: object) => ['observations', filter] as const,
  observation: (id: string) => ['observation', id] as const,
  followUps: (view: string) => ['followUps', view] as const,
  followUp: (id: string) => ['followUp', id] as const,
  categories: ['agendaCategories'] as const,
  agenda: (from: string, to: string) => ['agenda', from, to] as const,
  agendaItem: (id: string) => ['agendaItem', id] as const,
  achievements: ['achievements'] as const,
  achievement: (id: string) => ['achievement', id] as const,
  ideas: ['ideas'] as const,
  idea: (id: string) => ['idea', id] as const,
  reports: (filter: object) => ['reports', filter] as const,
  report: (id: string) => ['report', id] as const,
  meetings: (memberId: string) => ['meetings', memberId] as const,
  preferences: ['preferences'] as const,
  aiStatus: ['aiStatus'] as const,
  chatGpt: ['chatGpt'] as const,
  chatGptModels: ['chatGptModels'] as const,
  usage: ['aiUsage'] as const,
  sessions: ['sessions'] as const,
};

/** Invalidates everything derived from records (dashboards, lists) after a write. */
export function invalidateRecords(): Promise<void> {
  return queryClient.invalidateQueries({
    predicate: (q) => !['preferences', 'aiStatus', 'chatGpt', 'chatGptModels', 'sessions', 'competencies', 'agendaCategories'].includes(String(q.queryKey[0])),
  });
}

export const useActiveTeam = () => useQuery({ queryKey: keys.team('ACTIVE'), queryFn: () => teamApi.list({ status: 'ACTIVE' }) });
export const useCompetencies = () => useQuery({ queryKey: keys.competencies, queryFn: competencyApi.list, staleTime: 5 * 60_000 });
export const useCategories = () => useQuery({ queryKey: keys.categories, queryFn: agendaApi.categories, staleTime: 5 * 60_000 });
export const usePreferences = () => useQuery({ queryKey: keys.preferences, queryFn: preferencesApi.get });
export const useAiStatus = () => useQuery({ queryKey: keys.aiStatus, queryFn: aiApi.status });
/** True when AI features run on the manager's own ChatGPT plan. */
export const useUsesChatGptPlan = () => useAiStatus().data?.provider === 'chatgpt_subscription';
/** This manager's own ChatGPT plan connection; fetched only when the server runs that provider. */
export const useChatGptStatus = (enabled: boolean) =>
  useQuery({ queryKey: keys.chatGpt, queryFn: chatGptApi.status, enabled });
