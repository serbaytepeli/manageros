// Types mirror the DTOs of manager-core-service (/api/v1). Dates are ISO strings.
export type UUID = string;
export type ISODate = string; // yyyy-MM-dd
export type Instant = string; // ISO-8601 timestamp

/** Request shape derived from a response: nullable fields become optional, server-managed fields are removed. */
type RequestOf<T, K extends keyof T> = {
  [P in keyof Omit<T, K> as null extends Omit<T, K>[P] ? never : P]: Omit<T, K>[P];
} & {
  [P in keyof Omit<T, K> as null extends Omit<T, K>[P] ? P : never]?: Omit<T, K>[P];
} & { version?: number | null };

export type Role = 'SOFTWARE_DEVELOPER' | 'BUSINESS_ANALYST';
export type Seniority = 'JUNIOR' | 'MID' | 'SENIOR' | 'LEAD';
export type MemberStatus = 'ACTIVE' | 'ARCHIVED';
export type Sentiment = 'POSITIVE' | 'NEGATIVE' | 'NEUTRAL';
export type Priority = 'NORMAL' | 'HIGH' | 'CRITICAL';
export type FollowUpStatus = 'OPEN' | 'IN_PROGRESS' | 'WAITING_FOR_RESPONSE' | 'COMPLETED' | 'CANCELLED';
export type Recurrence = 'NONE' | 'DAILY' | 'WEEKDAYS' | 'WEEKLY';
export type FollowUpView = 'ALL' | 'TODAY' | 'OVERDUE' | 'UPCOMING' | 'CRITICAL' | 'WAITING' | 'OPEN' | 'COMPLETED';
export type ProjectStatus = 'NOT_STARTED' | 'IN_PROGRESS' | 'ON_TRACK' | 'AT_RISK' | 'DELAYED' | 'COMPLETED';
export type ImpactCategory =
  | 'OPERATIONAL_EFFICIENCY' | 'COST_REDUCTION' | 'REVENUE_CONTRIBUTION' | 'CUSTOMER_EXPERIENCE'
  | 'STAKEHOLDER_SATISFACTION' | 'DELIVERY_SPEED' | 'RISK_REDUCTION' | 'REGULATORY_COMPLIANCE'
  | 'TECHNICAL_IMPROVEMENT' | 'INNOVATION' | 'ENGINEERING_PRODUCTIVITY' | 'TEAM_DEVELOPMENT'
  | 'STRATEGIC_TRANSFORMATION';
export const IMPACT_CATEGORIES: ImpactCategory[] = [
  'OPERATIONAL_EFFICIENCY', 'COST_REDUCTION', 'REVENUE_CONTRIBUTION', 'CUSTOMER_EXPERIENCE',
  'STAKEHOLDER_SATISFACTION', 'DELIVERY_SPEED', 'RISK_REDUCTION', 'REGULATORY_COMPLIANCE',
  'TECHNICAL_IMPROVEMENT', 'INNOVATION', 'ENGINEERING_PRODUCTIVITY', 'TEAM_DEVELOPMENT',
  'STRATEGIC_TRANSFORMATION',
];
export type TimeHorizon = 'THREE_TO_SIX_MONTHS' | 'ONE_YEAR' | 'ONE_TO_THREE_YEARS';
export type Audience = 'PERSONAL' | 'TEAM' | 'DIRECT_MANAGER' | 'SENIOR_MANAGEMENT';
export type IdeaStatus = 'IDEA' | 'UNDER_EVALUATION' | 'PLANNED' | 'IN_PROGRESS' | 'IMPLEMENTED' | 'ARCHIVED';
export type ReportType =
  | 'ONE_TO_ONE_PREP' | 'ANNUAL_REVIEW' | 'MID_YEAR_REVIEW' | 'DEVELOPMENT_CONVERSATION' | 'CRITICAL_FEEDBACK'
  | 'OBSERVATION_SUMMARY' | 'WEEKLY_EXECUTIVE' | 'ACHIEVEMENT_NARRATIVE' | 'SELF_PERFORMANCE' | 'STRATEGY_ANALYSIS';
export const EMPLOYEE_REPORT_TYPES: ReportType[] = [
  'ONE_TO_ONE_PREP', 'ANNUAL_REVIEW', 'MID_YEAR_REVIEW', 'DEVELOPMENT_CONVERSATION', 'CRITICAL_FEEDBACK',
  'OBSERVATION_SUMMARY',
];
export type ReportStatus = 'DRAFT' | 'GENERATED' | 'REVIEWED' | 'ARCHIVED';
export type ReportTone = 'BALANCED_CONSTRUCTIVE' | 'DIRECT_EXPECTATION' | 'SUPPORTIVE_MOTIVATIONAL' | 'CONCISE_PROFESSIONAL';
export const REPORT_TONES: ReportTone[] = [
  'BALANCED_CONSTRUCTIVE', 'DIRECT_EXPECTATION', 'SUPPORTIVE_MOTIVATIONAL', 'CONCISE_PROFESSIONAL',
];
export const ACHIEVEMENT_FORMATS = [
  'AGENDA_ENTRY', 'EXECUTIVE_SUMMARY', 'EMAIL_DRAFT', 'VERBAL_15S', 'VERBAL_30S', 'VERBAL_60S',
  'PRESENTATION_2MIN', 'SLIDE_BULLETS', 'SELF_EVALUATION', 'LEADERSHIP_SUMMARY', 'BUSINESS_IMPACT_REPORT',
] as const;
export const STRATEGY_MODES = [
  'VISION_BUILDER', 'OPPORTUNITY_FINDER', 'STRATEGY_CHALLENGER', 'ROADMAP_BUILDER', 'EXECUTIVE_PITCH',
] as const;
export type RecordType = 'OBSERVATION' | 'FOLLOW_UP' | 'AGENDA_ITEM' | 'ACHIEVEMENT' | 'STRATEGIC_IDEA' | 'MEETING_NOTE'
  | 'COMPLETE_FOLLOW_UP' | 'RESCHEDULE_FOLLOW_UP';

export interface PageResponse<T> { items: T[]; page: number; size: number; totalItems: number; totalPages: number; }

export interface UserResponse { id: UUID; email: string; displayName: string; createdAt: Instant; }
export interface TokenResponse { accessToken: string; refreshToken: string; tokenType: string; expiresIn: number; user: UserResponse; }
export interface SessionResponse { id: UUID; deviceName: string | null; createdAt: Instant; lastUsedAt: Instant | null; expiresAt: Instant; current: boolean; }

export interface PreferencesResponse {
  language: 'tr' | 'en'; timeZone: string; theme: 'SYSTEM' | 'LIGHT' | 'DARK'; aiEnabled: boolean;
  externalAiConsentAt: Instant | null; notificationPrivacy: 'GENERIC' | 'DETAILED'; briefingEnabled: boolean;
  briefingTime: string; briefingWeekdays: string; weeklyReminderEnabled: boolean; weeklyReminderDay: number;
  weeklyReminderTime: string; defaultReminderTime: string; archivedMemberRetentionDays: number | null;
  reportRetentionDays: number | null; version: number;
}
export type UpdatePreferencesRequest = Omit<PreferencesResponse, 'externalAiConsentAt'>;

export interface TeamMember {
  id: UUID; firstName: string; lastName: string; displayName: string | null; fullName: string; role: Role;
  seniority: Seniority | null; customTitle: string | null; joinedOn: ISODate | null; leftOn: ISODate | null;
  profileNotes: string | null; status: MemberStatus; archivedAt: Instant | null; createdAt: Instant; updatedAt: Instant; version: number;
}
export interface TeamMemberRequest {
  firstName: string; lastName: string; displayName?: string | null; role: Role; seniority?: Seniority | null;
  customTitle?: string | null; joinedOn?: ISODate | null; profileNotes?: string | null; roleEffectiveFrom?: ISODate | null; version?: number | null;
}
export interface RoleHistory { role: Role; seniority: Seniority | null; customTitle: string | null; effectiveFrom: ISODate; recordedAt: Instant; }
export interface TeamMemberDetail { member: TeamMember; roleHistory: RoleHistory[]; }

/** Built-in entries have a `code` and no `name`; show them with `competencyLabel`, never by id. */
export interface Competency { id: UUID; code: string | null; name: string | null; applicableRole: Role | null; archived: boolean; sortOrder: number; builtIn: boolean; version: number; }

export interface Observation {
  id: UUID; teamMemberId: UUID; teamMemberName: string; observedOn: ISODate; title: string | null; originalText: string;
  refinedText: string | null; sentiment: Sentiment; competencyIds: UUID[]; projectReference: string | null; context: string | null;
  businessImpact: string | null; source: 'MANUAL' | 'SMART_CAPTURE' | 'MEETING'; createdAt: Instant; updatedAt: Instant; version: number;
}
export interface ObservationRequest {
  teamMemberId: UUID; observedOn: ISODate; title: string; originalText: string; refinedText?: string | null;
  sentiment: Sentiment; competencyIds?: UUID[]; projectReference?: string | null; context?: string | null;
  businessImpact?: string | null; version?: number | null;
}
export interface Coverage {
  teamMemberId: UUID; periodStart: ISODate; periodEnd: ISODate; totalObservations: number;
  monthlyDistribution: { month: string; count: number }[]; sentimentDistribution: Partial<Record<Sentiment, number>>;
  competencyCoverage: { competencyId: UUID; count: number }[]; uncoveredCompetencyIds: UUID[];
  mostRecentObservation: ISODate | null; limitedCoverageMonths: string[]; potentialRecencyBias: boolean;
  unevenCoverage: boolean; insufficientData: boolean; warnings: string[];
}

export interface FollowUp {
  id: UUID; title: string; description: string | null; teamMemberId: UUID | null; teamMemberName: string | null;
  projectReference: string | null; observationId: UUID | null; strategicIdeaId: UUID | null; priority: Priority;
  status: FollowUpStatus; originalDueDate: ISODate | null; dueDate: ISODate | null; reminderAt: Instant | null;
  recurrence: Recurrence; remindUntilCompleted: boolean; overdue: boolean; deadlineChanged: boolean;
  completionNotes: string | null; completedAt: Instant | null; createdAt: Instant; updatedAt: Instant; version: number;
}
export interface FollowUpRequest {
  title: string; description?: string | null; teamMemberId?: UUID | null; projectReference?: string | null;
  observationId?: UUID | null; strategicIdeaId?: UUID | null; priority: Priority; dueDate?: ISODate | null;
  reminderAt?: Instant | null; recurrence?: Recurrence; remindUntilCompleted?: boolean; version?: number | null;
}
export interface FollowUpHistory {
  id: UUID; eventType: string; fromStatus: FollowUpStatus | null; toStatus: FollowUpStatus | null;
  fromDueDate: ISODate | null; toDueDate: ISODate | null; note: string | null; createdAt: Instant;
}
export interface FollowUpDetail { followUp: FollowUp; history: FollowUpHistory[]; }
export interface FollowUpCounts { today: number; overdue: number; upcoming: number; critical: number; waiting: number; open: number; }

/** Built-in categories have a `code` and no `name`; show them with `agendaCategoryLabel`, never by id. */
export interface AgendaCategory { id: UUID; code: string | null; name: string | null; sortOrder: number; enabled: boolean; builtIn: boolean; version: number; }
export interface AgendaItem {
  id: UUID; categoryId: UUID; title: string; description: string | null; priority: Priority | null; projectReference: string | null;
  status: ProjectStatus | null; relevantDate: ISODate; businessImpact: string | null; nextAction: string | null;
  targetDate: ISODate | null; includeInReport: boolean; followUpId: UUID | null; achievementId: UUID | null;
  strategicIdeaId: UUID | null; carriedFromId: UUID | null; stale: boolean; createdAt: Instant; updatedAt: Instant; version: number;
}
export interface AgendaItemRequest {
  categoryId: UUID; title: string; description?: string | null; priority: Priority; projectReference?: string | null;
  status: ProjectStatus; relevantDate: ISODate; businessImpact?: string | null; nextAction?: string | null;
  targetDate?: ISODate | null; includeInReport: boolean; followUpId?: UUID | null; achievementId?: UUID | null;
  strategicIdeaId?: UUID | null; version?: number | null;
}

export interface Metric { name: string; value: string; unit?: string | null; }
export interface Achievement {
  id: UUID; title: string; description: string; achievedOn: ISODate; projectReference: string | null; problem: string | null;
  challenges: string | null; actions: string | null; teamContribution: string | null; managerContribution: string | null;
  result: string | null; evidence: string | null; impactCategories: ImpactCategory[]; metrics: Metric[]; teamMemberIds: UUID[];
  sourceStrategicIdeaId: UUID | null; includeInReport: boolean; missingInformation: string[]; createdAt: Instant; updatedAt: Instant; version: number;
}
export type AchievementRequest = RequestOf<Achievement, 'id' | 'sourceStrategicIdeaId' | 'missingInformation' | 'createdAt' | 'updatedAt' | 'version'>;

export interface StrategicIdea {
  id: UUID; title: string; description: string; currentProblem: string | null; currentState: string | null; desiredState: string | null;
  projectReference: string | null; strategicObjective: string | null; timeHorizon: TimeHorizon | null; targetAudience: Audience | null;
  status: IdeaStatus; expectedBenefits: string | null; dependencies: string | null; risks: string | null; tags: string[];
  achievementIds: UUID[]; includeInReport: boolean; createdAt: Instant; updatedAt: Instant; version: number;
}
export type StrategicIdeaRequest = RequestOf<StrategicIdea, 'id' | 'createdAt' | 'updatedAt' | 'version'>;

export interface MeetingNote {
  id: UUID; teamMemberId: UUID; teamMemberName: string; reportId: UUID | null; meetingDate: ISODate; title: string | null;
  notes: string; employeeFeedback: string | null; managerCommitments: string | null; agreedActions: string | null;
  source: string; createdAt: Instant; updatedAt: Instant; version: number;
}
export interface MeetingNoteRequest {
  teamMemberId: UUID; reportId?: UUID | null; meetingDate: ISODate; title: string; notes: string;
  employeeFeedback?: string | null; managerCommitments?: string | null; agreedActions?: string | null; version?: number | null;
}

export interface ReportSummary {
  id: UUID; reportType: ReportType; title: string; teamMemberId: UUID | null; teamMemberName: string | null;
  strategicIdeaId: UUID | null; achievementId: UUID | null; periodStart: ISODate | null; periodEnd: ISODate | null;
  language: string; tone: string | null; variant: string | null; status: ReportStatus; currentVersion: number;
  aiGenerated: boolean; simulated: boolean; generatedAt: Instant | null; reviewedAt: Instant | null; createdAt: Instant; updatedAt: Instant; version: number;
}
export interface ReportReference { sourceType: string; sourceId: UUID; label: string; date: ISODate | null; }
export interface ReportResponse {
  summary: ReportSummary; content: string; warnings: string[]; references: ReportReference[];
  versions: { versionNumber: number; origin: string; createdAt: Instant }[]; promptVersion: string | null;
  aiProvider: string | null; aiModel: string | null; requiresReviewBeforeSharing: boolean;
}
export interface GenerateReportRequest {
  reportType: ReportType; teamMemberId?: UUID | null; strategicIdeaId?: UUID | null; achievementId?: UUID | null;
  periodStart?: ISODate | null; periodEnd?: ISODate | null; language: 'tr' | 'en'; tone?: ReportTone | null;
  variant?: string | null; instructions?: string | null;
}

export interface AiStatus {
  aiEnabled: boolean; available: boolean; provider: string; model: string | null; simulated: boolean; external: boolean;
  processingDestination: string; consentRequired: boolean; consentGranted: boolean; speechAvailable: boolean;
  speechExternal: boolean; speechSimulated: boolean;
}
/** Only CONNECTED is usable. UNVERIFIED: signed in, but the model list could not be read yet. */
export type ChatGptConnectionStatus =
  | 'NOT_CONNECTED' | 'CONNECTED' | 'REAUTH_REQUIRED' | 'PLAN_USAGE_DISABLED' | 'NOT_ELIGIBLE' | 'UNVERIFIED';
export type ChatGptAttemptOutcome =
  | 'PENDING' | 'COMPLETING' | 'CONNECTED' | 'UNVERIFIED' | 'NOT_ELIGIBLE' | 'PLAN_USAGE_DISABLED' | 'DENIED' | 'FAILED' | 'EXPIRED'
  /** Account switch rejected because the new account was not usable; the current connection was kept. */
  | 'SWITCH_FAILED';
/** The signed-in manager's own ChatGPT plan connection (Sign in with ChatGPT). Never contains tokens. */
export interface ChatGptStatus {
  providerActive: boolean; status: ChatGptConnectionStatus; email: string | null; model: string | null;
  connectedAt: Instant | null; lastErrorCode: string | null; lastErrorAt: Instant | null;
  pending: { connectUrl: string; expiresAt: Instant } | null;
  lastAttempt: { outcome: ChatGptAttemptOutcome; code: string | null; at: Instant } | null;
  /** A sign-in is waiting for the browser or its tokens are being validated: keep polling. */
  inProgress: boolean;
}
export interface ChatGptConnectStart { connectUrl: string; expiresAt: Instant; callbackPort: number }
export interface ChatGptModels { models: { slug: string; displayName: string }[]; selected: string | null }
export interface UsageSummary {
  since: Instant; totalRequests: number; failedRequests: number; simulatedRequests: number; inputTokens: number;
  outputTokens: number; estimatedCostUsd: number | null; dailyLimit: number; usedToday: number;
  byFeature: { feature: string; requests: number; failures: number; inputTokens: number; outputTokens: number }[];
}

export interface Proposal {
  proposalId: string; type: RecordType; title: string; description: string | null; sourceText: string | null;
  teamMemberId: UUID | null; teamMemberName: string | null; candidateMembers: { id: UUID; name: string }[];
  unresolvedMention: string | null; sentiment: Sentiment | null; competencyIds: UUID[]; dueDate: ISODate | null;
  dueDateText: string | null; priority: Priority | null; projectReference: string | null; impactCategories: string[];
  agendaCategoryId: UUID | null; timeHorizon: TimeHorizon | null; confidence: number; needsClarification: boolean;
  clarifications: string[];
  /** Explicitly requested reminder, already converted to an instant in the manager's time zone. */
  reminderAt?: Instant | null; reminderText?: string | null;
  /** The existing follow-up a COMPLETE_FOLLOW_UP / RESCHEDULE_FOLLOW_UP proposal acts on. */
  targetFollowUp?: FollowUpCandidate | null; candidateFollowUps?: FollowUpCandidate[];
  /** Requested reminder day when no time was said (clarification REMINDER_TIME_REQUIRED). */
  reminderDate?: ISODate | null;
}
export interface FollowUpCandidate { id: UUID; title: string; teamMemberName: string | null; dueDate: ISODate | null; }
export interface FollowUpActionRequest { followUpId: UUID; dueDate?: ISODate | null; reminderAt?: Instant | null; }
export interface CaptureDraft {
  id: UUID; status: 'PENDING_REVIEW' | 'CONFIRMED' | 'DISCARDED'; inputText: string; language: string;
  proposals: Proposal[]; simulated: boolean; provider: string; model: string | null; createdAt: Instant; expiresAt: Instant;
}
export interface ConfirmRecord {
  type: RecordType; proposalId?: string | null; followUpAction?: FollowUpActionRequest;
  observation?: ObservationRequest; followUp?: FollowUpRequest;
  agendaItem?: AgendaItemRequest; achievement?: AchievementRequest; strategicIdea?: StrategicIdeaRequest; meetingNote?: MeetingNoteRequest;
}
export interface ConfirmResponse { draftId: UUID; created: { type: RecordType; id: UUID; proposalId: string | null; title: string }[]; }

export interface WeeklyReportReminder { due: boolean; weekStart: ISODate; weekEnd: ISODate; lastWeeklyReportAt: Instant | null; }
export interface MemberCoverage { teamMemberId: UUID; name: string; lastObservation: ISODate | null; daysSince: number | null; }
export interface Dashboard {
  today: ISODate; timeZone: string; activeTeamMembers: number; followUpCounts: FollowUpCounts; todayFollowUps: FollowUp[];
  overdueFollowUps: FollowUp[]; criticalFollowUps: FollowUp[]; pendingResponses: FollowUp[]; recentObservations: Observation[];
  weeklyAgendaItems: number; recentAchievements: Achievement[]; activeStrategicIdeas: number; strategicIdeas: StrategicIdea[];
  recentReports: ReportSummary[]; weeklyReportReminder: WeeklyReportReminder;
}
export interface Briefing {
  date: ISODate; today: FollowUp[]; overdue: FollowUp[]; critical: FollowUp[]; pendingResponses: FollowUp[];
  upcomingDeadlines: FollowUp[]; weeklyReportReminder: WeeklyReportReminder; limitedObservationCoverage: MemberCoverage[];
}
