import { http, newIdempotencyKey } from './client';
import type {
  Achievement, AchievementRequest, AgendaCategory, AgendaItem, AgendaItemRequest, AiStatus, Briefing, CaptureDraft,
  ChatGptConnectStart, ChatGptModels, ChatGptStatus,
  Competency, ConfirmRecord, ConfirmResponse, Coverage, Dashboard, FollowUp, FollowUpCounts, FollowUpDetail,
  FollowUpRequest, FollowUpStatus, FollowUpView, GenerateReportRequest, ISODate, MeetingNote, MeetingNoteRequest,
  MemberStatus, Observation, ObservationRequest, PageResponse, PreferencesResponse, ReportResponse, ReportSummary,
  ReportType, SessionResponse, Sentiment, StrategicIdea, StrategicIdeaRequest, TeamMember, TeamMemberDetail,
  TeamMemberRequest, TokenResponse, UpdatePreferencesRequest, UsageSummary, UserResponse, UUID,
} from './types';

const r = http.request;

export const authApi = {
  register: (body: { email: string; password: string; displayName: string; language: string; timeZone: string; deviceName: string }) =>
    r<TokenResponse>('/api/v1/auth/register', { method: 'POST', body, anonymous: true }),
  login: (body: { email: string; password: string; deviceName: string }) =>
    r<TokenResponse>('/api/v1/auth/login', { method: 'POST', body, anonymous: true }),
  logout: () => r<void>('/api/v1/auth/logout', { method: 'POST' }),
  logoutAll: () => r<void>('/api/v1/auth/logout-all', { method: 'POST' }),
  sessions: () => r<SessionResponse[]>('/api/v1/auth/sessions'),
  revokeSession: (id: UUID) => r<void>(`/api/v1/auth/sessions/${id}`, { method: 'DELETE' }),
  changePassword: (currentPassword: string, newPassword: string) =>
    r<void>('/api/v1/auth/change-password', { method: 'POST', body: { currentPassword, newPassword } }),
  me: () => r<UserResponse>('/api/v1/users/me'),
};

export const preferencesApi = {
  get: () => r<PreferencesResponse>('/api/v1/preferences'),
  update: (body: UpdatePreferencesRequest) => r<PreferencesResponse>('/api/v1/preferences', { method: 'PUT', body }),
  setExternalAiConsent: (granted: boolean) =>
    r<PreferencesResponse>('/api/v1/preferences/external-ai-consent', { method: 'POST', body: { granted } }),
};

export const dashboardApi = {
  get: () => r<Dashboard>('/api/v1/dashboard'),
  briefing: () => r<Briefing>('/api/v1/dashboard/briefing'),
};

export const teamApi = {
  list: (q?: { status?: MemberStatus; q?: string }) => r<TeamMember[]>('/api/v1/team-members', { query: q }),
  get: (id: UUID) => r<TeamMemberDetail>(`/api/v1/team-members/${id}`),
  create: (body: TeamMemberRequest) =>
    r<TeamMember>('/api/v1/team-members', { method: 'POST', body, idempotencyKey: newIdempotencyKey() }),
  update: (id: UUID, body: TeamMemberRequest) => r<TeamMember>(`/api/v1/team-members/${id}`, { method: 'PUT', body }),
  archive: (id: UUID, leftOn?: ISODate) =>
    r<TeamMember>(`/api/v1/team-members/${id}/archive`, { method: 'POST', body: { leftOn: leftOn ?? null } }),
  restore: (id: UUID) => r<TeamMember>(`/api/v1/team-members/${id}/restore`, { method: 'POST' }),
  permanentDelete: (id: UUID, confirmName: string) =>
    r<void>(`/api/v1/team-members/${id}/permanent-delete`, { method: 'POST', body: { confirmName } }),
};

export const competencyApi = {
  list: () => r<Competency[]>('/api/v1/competencies'),
};

export const observationApi = {
  search: (q: { teamMemberId?: UUID; sentiment?: Sentiment; q?: string; page?: number; size?: number }) =>
    r<PageResponse<Observation>>('/api/v1/observations', { query: q }),
  get: (id: UUID) => r<Observation>(`/api/v1/observations/${id}`),
  create: (body: ObservationRequest, idempotencyKey: string) =>
    r<Observation>('/api/v1/observations', { method: 'POST', body, idempotencyKey }),
  update: (id: UUID, body: ObservationRequest) => r<Observation>(`/api/v1/observations/${id}`, { method: 'PUT', body }),
  remove: (id: UUID) => r<void>(`/api/v1/observations/${id}`, { method: 'DELETE' }),
  coverage: (teamMemberId: UUID) => r<Coverage>(`/api/v1/observations/coverage/${teamMemberId}`),
};

export const followUpApi = {
  search: (q: { view?: FollowUpView; teamMemberId?: UUID; status?: FollowUpStatus; page?: number; size?: number }) =>
    r<PageResponse<FollowUp>>('/api/v1/follow-ups', { query: q }),
  counts: () => r<FollowUpCounts>('/api/v1/follow-ups/counts'),
  open: () => r<FollowUp[]>('/api/v1/follow-ups/open'),
  get: (id: UUID) => r<FollowUpDetail>(`/api/v1/follow-ups/${id}`),
  create: (body: FollowUpRequest, idempotencyKey: string) =>
    r<FollowUp>('/api/v1/follow-ups', { method: 'POST', body, idempotencyKey }),
  update: (id: UUID, body: FollowUpRequest) => r<FollowUp>(`/api/v1/follow-ups/${id}`, { method: 'PUT', body }),
  remove: (id: UUID) => r<void>(`/api/v1/follow-ups/${id}`, { method: 'DELETE' }),
  complete: (id: UUID, version: number, completionNotes?: string) =>
    r<FollowUp>(`/api/v1/follow-ups/${id}/complete`, { method: 'POST', body: { completionNotes: completionNotes ?? null, version } }),
  reopen: (id: UUID, version: number) =>
    r<FollowUp>(`/api/v1/follow-ups/${id}/reopen`, { method: 'POST', query: { version } }),
  reschedule: (id: UUID, version: number, dueDate: ISODate, reason?: string) =>
    r<FollowUp>(`/api/v1/follow-ups/${id}/reschedule`, { method: 'POST', body: { dueDate, reminderAt: null, reason: reason ?? null, version } }),
  snooze: (id: UUID, version: number, until: string) =>
    r<FollowUp>(`/api/v1/follow-ups/${id}/snooze`, { method: 'POST', body: { until, version } }),
  setStatus: (id: UUID, version: number, status: FollowUpStatus, note?: string) =>
    r<FollowUp>(`/api/v1/follow-ups/${id}/status`, { method: 'POST', body: { status, note: note ?? null, version } }),
  addNote: (id: UUID, note: string) => r<unknown>(`/api/v1/follow-ups/${id}/notes`, { method: 'POST', body: { note } }),
};

export const agendaApi = {
  categories: () => r<AgendaCategory[]>('/api/v1/agenda/categories'),
  createCategory: (name: string) => r<AgendaCategory>('/api/v1/agenda/categories', { method: 'POST', body: { name } }),
  updateCategory: (id: UUID, body: { name?: string; enabled?: boolean; version: number }) =>
    r<AgendaCategory>(`/api/v1/agenda/categories/${id}`, { method: 'PUT', body }),
  items: (from: ISODate, to: ISODate) => r<AgendaItem[]>('/api/v1/agenda/items', { query: { from, to } }),
  get: (id: UUID) => r<AgendaItem>(`/api/v1/agenda/items/${id}`),
  create: (body: AgendaItemRequest, idempotencyKey: string) =>
    r<AgendaItem>('/api/v1/agenda/items', { method: 'POST', body, idempotencyKey }),
  update: (id: UUID, body: AgendaItemRequest) => r<AgendaItem>(`/api/v1/agenda/items/${id}`, { method: 'PUT', body }),
  remove: (id: UUID) => r<void>(`/api/v1/agenda/items/${id}`, { method: 'DELETE' }),
  carryForwardCandidates: (periodStart: ISODate) =>
    r<AgendaItem[]>('/api/v1/agenda/carry-forward-candidates', { query: { periodStart } }),
  carryForward: (itemIds: UUID[], targetDate: ISODate) =>
    r<AgendaItem[]>('/api/v1/agenda/carry-forward', { method: 'POST', body: { itemIds, targetDate } }),
};

export const achievementApi = {
  list: () => r<Achievement[]>('/api/v1/achievements'),
  get: (id: UUID) => r<Achievement>(`/api/v1/achievements/${id}`),
  create: (body: AchievementRequest, idempotencyKey: string) =>
    r<Achievement>('/api/v1/achievements', { method: 'POST', body, idempotencyKey }),
  update: (id: UUID, body: AchievementRequest) => r<Achievement>(`/api/v1/achievements/${id}`, { method: 'PUT', body }),
  remove: (id: UUID) => r<void>(`/api/v1/achievements/${id}`, { method: 'DELETE' }),
};

export const strategyApi = {
  list: (includeArchived = false) => r<StrategicIdea[]>('/api/v1/strategic-ideas', { query: { includeArchived } }),
  get: (id: UUID) => r<StrategicIdea>(`/api/v1/strategic-ideas/${id}`),
  create: (body: StrategicIdeaRequest, idempotencyKey: string) =>
    r<StrategicIdea>('/api/v1/strategic-ideas', { method: 'POST', body, idempotencyKey }),
  update: (id: UUID, body: StrategicIdeaRequest) => r<StrategicIdea>(`/api/v1/strategic-ideas/${id}`, { method: 'PUT', body }),
  archive: (id: UUID) => r<StrategicIdea>(`/api/v1/strategic-ideas/${id}/archive`, { method: 'POST' }),
  remove: (id: UUID) => r<void>(`/api/v1/strategic-ideas/${id}`, { method: 'DELETE' }),
  convertToAchievement: (id: UUID, body: { confirmation: string; achievedOn: ISODate; actualResult: string }) =>
    r<Achievement>(`/api/v1/strategic-ideas/${id}/convert-to-achievement`, { method: 'POST', body }),
};

export const meetingApi = {
  list: (teamMemberId?: UUID) => r<MeetingNote[]>('/api/v1/meeting-notes', { query: { teamMemberId } }),
  create: (body: MeetingNoteRequest, idempotencyKey: string) =>
    r<MeetingNote>('/api/v1/meeting-notes', { method: 'POST', body, idempotencyKey }),
};

export const reportApi = {
  list: (q: { type?: ReportType; teamMemberId?: UUID } = {}) => r<ReportSummary[]>('/api/v1/reports', { query: q }),
  get: (id: UUID) => r<ReportResponse>(`/api/v1/reports/${id}`),
  generate: (body: GenerateReportRequest) =>
    r<ReportResponse>('/api/v1/reports/generate', { method: 'POST', body, idempotencyKey: newIdempotencyKey() }),
  regenerate: (id: UUID) => r<ReportResponse>(`/api/v1/reports/${id}/regenerate`, { method: 'POST' }),
  updateContent: (id: UUID, body: { title: string; content: string; origin: 'EDITED' | 'REFINED'; version: number }) =>
    r<ReportResponse>(`/api/v1/reports/${id}/content`, { method: 'PUT', body }),
  review: (id: UUID) => r<ReportResponse>(`/api/v1/reports/${id}/review`, { method: 'POST' }),
  archive: (id: UUID) => r<ReportResponse>(`/api/v1/reports/${id}/archive`, { method: 'POST' }),
  refine: (id: UUID, instruction: string, text: string) =>
    r<{ original: string; refined: string; simulated: boolean }>(`/api/v1/reports/${id}/refine`, { method: 'POST', body: { instruction, text } }),
  export: (id: UUID) => r<{ format: string; fileName: string; content: string }>(`/api/v1/reports/${id}/export`, { query: { format: 'markdown' } }),
  remove: (id: UUID) => r<void>(`/api/v1/reports/${id}`, { method: 'DELETE' }),
};

export const aiApi = {
  status: () => r<AiStatus>('/api/v1/ai/status'),
  usage: (days = 30) => r<UsageSummary>('/api/v1/ai-usage', { query: { days } }),
  refine: (text: string, instruction: string, language: string) =>
    r<{ original: string; refined: string; simulated: boolean; provider: string }>('/api/v1/ai/refine', { method: 'POST', body: { text, instruction, language } }),
};

/** The manager's own ChatGPT plan connection. The sign-in itself runs in a browser on the ManagerOS Mac. */
export const chatGptApi = {
  status: () => r<ChatGptStatus>('/api/v1/ai/chatgpt'),
  connect: (newAccount = false) => r<ChatGptConnectStart>('/api/v1/ai/chatgpt/connect', { method: 'POST', body: { newAccount } }),
  recheck: () => r<ChatGptStatus>('/api/v1/ai/chatgpt/recheck', { method: 'POST' }),
  models: () => r<ChatGptModels>('/api/v1/ai/chatgpt/models'),
  selectModel: (model: string) => r<ChatGptModels>('/api/v1/ai/chatgpt/model', { method: 'PUT', body: { model } }),
  disconnect: (forgetAccount = false) =>
    r<{ revoked: boolean; hadTokens: boolean }>('/api/v1/ai/chatgpt/connection', { method: 'DELETE', query: { forgetAccount } }),
};

export const captureApi = {
  /** With `teamMemberId` (task from a member's page) proposals that name nobody are assigned to that member. */
  analyze: (text: string, language: string, teamMemberId?: UUID) =>
    r<CaptureDraft>('/api/v1/smart-capture/analyze', { method: 'POST', body: teamMemberId ? { text, language, teamMemberId } : { text, language } }),
  get: (id: UUID) => r<CaptureDraft>(`/api/v1/smart-capture/drafts/${id}`),
  confirm: (id: UUID, records: ConfirmRecord[], idempotencyKey: string) =>
    r<ConfirmResponse>(`/api/v1/smart-capture/drafts/${id}/confirm`, { method: 'POST', body: { records }, idempotencyKey }),
  discard: (id: UUID) => r<CaptureDraft>(`/api/v1/smart-capture/drafts/${id}/discard`, { method: 'POST' }),
  transcribe: (uri: string, mimeType: string, language: string) => {
    const form = new FormData();
    // React Native's FormData accepts a file descriptor object for local URIs.
    form.append('audio', { uri, name: 'capture.m4a', type: mimeType } as unknown as Blob);
    return r<{ text: string; simulated: boolean; provider: string }>('/api/v1/smart-capture/transcriptions', {
      method: 'POST', form, query: { language },
    });
  },
};

export const privacyApi = {
  export: () => r<Record<string, unknown>>('/api/v1/privacy/export'),
  eraseContent: (password: string, confirmation: string) =>
    r<void>('/api/v1/privacy/erase-content', { method: 'POST', body: { password, confirmation } }),
  deleteAccount: (password: string, confirmation: string) =>
    r<void>('/api/v1/privacy/delete-account', { method: 'POST', body: { password, confirmation } }),
};
