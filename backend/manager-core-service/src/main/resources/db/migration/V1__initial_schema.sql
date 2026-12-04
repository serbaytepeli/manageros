-- ManagerOS core schema (PostgreSQL 16)
-- Conventions: UUID primary keys, TIMESTAMPTZ (UTC) for instants, DATE for calendar dates.
-- Cross-user reference prevention: owned tables expose UNIQUE (id, owner_id) and referencing
-- tables use composite foreign keys (child_id, owner_id) so a row can never point at another
-- manager's data, even if application checks were bypassed.
-- Columns suffixed with _enc hold AES-256-GCM ciphertext produced by the application.

CREATE TABLE users (
    id              UUID PRIMARY KEY,
    email           VARCHAR(320) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    display_name    VARCHAR(120) NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    password_changed_at TIMESTAMPTZ NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT ck_users_email_lower CHECK (email = lower(email))
);

CREATE TABLE user_preferences (
    user_id                     UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    language                    VARCHAR(5)  NOT NULL DEFAULT 'tr',
    time_zone                   VARCHAR(64) NOT NULL DEFAULT 'Europe/Istanbul',
    theme                       VARCHAR(10) NOT NULL DEFAULT 'SYSTEM',
    ai_enabled                  BOOLEAN     NOT NULL DEFAULT TRUE,
    external_ai_consent_at      TIMESTAMPTZ,
    notification_privacy        VARCHAR(10) NOT NULL DEFAULT 'GENERIC',
    briefing_enabled            BOOLEAN     NOT NULL DEFAULT TRUE,
    briefing_time               TIME        NOT NULL DEFAULT '08:30',
    briefing_weekdays           VARCHAR(20) NOT NULL DEFAULT '1,2,3,4,5',
    weekly_reminder_enabled     BOOLEAN     NOT NULL DEFAULT TRUE,
    weekly_reminder_day         SMALLINT    NOT NULL DEFAULT 5,
    weekly_reminder_time        TIME        NOT NULL DEFAULT '15:00',
    default_reminder_time       TIME        NOT NULL DEFAULT '09:00',
    archived_member_retention_days INTEGER,
    report_retention_days       INTEGER,
    updated_at                  TIMESTAMPTZ NOT NULL,
    version                     BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT ck_pref_language CHECK (language IN ('tr', 'en')),
    CONSTRAINT ck_pref_theme CHECK (theme IN ('SYSTEM', 'LIGHT', 'DARK')),
    CONSTRAINT ck_pref_notification_privacy CHECK (notification_privacy IN ('GENERIC', 'DETAILED')),
    CONSTRAINT ck_pref_weekly_day CHECK (weekly_reminder_day BETWEEN 1 AND 7),
    CONSTRAINT ck_pref_retention CHECK ((archived_member_retention_days IS NULL OR archived_member_retention_days >= 30)
        AND (report_retention_days IS NULL OR report_retention_days >= 30))
);

CREATE TABLE auth_sessions (
    id              UUID PRIMARY KEY,
    user_id         UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    device_name     VARCHAR(120),
    created_at      TIMESTAMPTZ  NOT NULL,
    last_used_at    TIMESTAMPTZ  NOT NULL,
    expires_at      TIMESTAMPTZ  NOT NULL,
    revoked_at      TIMESTAMPTZ,
    revoke_reason   VARCHAR(40)
);
CREATE INDEX ix_auth_sessions_user ON auth_sessions (user_id);

CREATE TABLE refresh_tokens (
    id              UUID PRIMARY KEY,
    session_id      UUID        NOT NULL REFERENCES auth_sessions (id) ON DELETE CASCADE,
    token_hash      VARCHAR(64)    NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL,
    expires_at      TIMESTAMPTZ NOT NULL,
    used_at         TIMESTAMPTZ,
    CONSTRAINT uq_refresh_token_hash UNIQUE (token_hash)
);
CREATE INDEX ix_refresh_tokens_session ON refresh_tokens (session_id);

CREATE TABLE team_members (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    first_name      VARCHAR(80)  NOT NULL,
    last_name       VARCHAR(80)  NOT NULL,
    display_name    VARCHAR(80),
    role            VARCHAR(30)  NOT NULL,
    seniority       VARCHAR(20)  NOT NULL,
    custom_title    VARCHAR(120),
    joined_on       DATE,
    left_on         DATE,
    profile_notes_enc TEXT,
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    archived_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_team_members_owner UNIQUE (id, owner_id),
    CONSTRAINT ck_team_members_role CHECK (role IN ('SOFTWARE_DEVELOPER', 'BUSINESS_ANALYST')),
    CONSTRAINT ck_team_members_seniority CHECK (seniority IN ('JUNIOR', 'MID', 'SENIOR', 'LEAD')),
    CONSTRAINT ck_team_members_status CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    CONSTRAINT ck_team_members_dates CHECK (left_on IS NULL OR joined_on IS NULL OR left_on >= joined_on)
);
CREATE INDEX ix_team_members_owner_status ON team_members (owner_id, status);

CREATE TABLE team_member_role_history (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL,
    team_member_id  UUID         NOT NULL,
    role            VARCHAR(30)  NOT NULL,
    seniority       VARCHAR(20)  NOT NULL,
    custom_title    VARCHAR(120),
    effective_from  DATE         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_role_history_member FOREIGN KEY (team_member_id, owner_id)
        REFERENCES team_members (id, owner_id) ON DELETE CASCADE
);
CREATE INDEX ix_role_history_member ON team_member_role_history (team_member_id);

CREATE TABLE competency_categories (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    code            VARCHAR(60),
    name            VARCHAR(120),
    applicable_role VARCHAR(30),
    archived        BOOLEAN      NOT NULL DEFAULT FALSE,
    sort_order      INTEGER      NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_competency_owner UNIQUE (id, owner_id),
    CONSTRAINT uq_competency_code UNIQUE (owner_id, code),
    CONSTRAINT ck_competency_named CHECK (code IS NOT NULL OR name IS NOT NULL),
    CONSTRAINT ck_competency_role CHECK (applicable_role IS NULL OR applicable_role IN ('SOFTWARE_DEVELOPER', 'BUSINESS_ANALYST'))
);

CREATE TABLE observations (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    team_member_id  UUID         NOT NULL,
    observed_on     DATE         NOT NULL,
    title_enc       TEXT         NOT NULL,
    original_text_enc TEXT       NOT NULL,
    refined_text_enc TEXT,
    sentiment       VARCHAR(10)  NOT NULL,
    project_reference VARCHAR(200),
    context_enc     TEXT,
    business_impact_enc TEXT,
    source          VARCHAR(20)  NOT NULL DEFAULT 'MANUAL',
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_observations_owner UNIQUE (id, owner_id),
    CONSTRAINT fk_observations_member FOREIGN KEY (team_member_id, owner_id)
        REFERENCES team_members (id, owner_id) ON DELETE CASCADE,
    CONSTRAINT ck_observations_sentiment CHECK (sentiment IN ('POSITIVE', 'NEGATIVE', 'NEUTRAL')),
    CONSTRAINT ck_observations_source CHECK (source IN ('MANUAL', 'SMART_CAPTURE', 'MEETING'))
);
CREATE INDEX ix_observations_owner_date ON observations (owner_id, observed_on DESC);
CREATE INDEX ix_observations_member_date ON observations (team_member_id, observed_on DESC);

CREATE TABLE observation_categories (
    observation_id  UUID NOT NULL REFERENCES observations (id) ON DELETE CASCADE,
    competency_id   UUID NOT NULL REFERENCES competency_categories (id) ON DELETE CASCADE,
    PRIMARY KEY (observation_id, competency_id)
);
CREATE INDEX ix_observation_categories_competency ON observation_categories (competency_id);

CREATE TABLE strategic_ideas (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title_enc       TEXT         NOT NULL,
    description_enc TEXT         NOT NULL,
    current_problem_enc TEXT,
    current_state_enc TEXT,
    desired_state_enc TEXT,
    project_reference VARCHAR(200),
    strategic_objective_enc TEXT,
    time_horizon    VARCHAR(20)  NOT NULL DEFAULT 'ONE_YEAR',
    target_audience VARCHAR(30)  NOT NULL DEFAULT 'DIRECT_MANAGER',
    status          VARCHAR(20)  NOT NULL DEFAULT 'IDEA',
    expected_benefits_enc TEXT,
    dependencies_enc TEXT,
    risks_enc       TEXT,
    include_in_report BOOLEAN    NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_strategic_ideas_owner UNIQUE (id, owner_id),
    CONSTRAINT ck_ideas_horizon CHECK (time_horizon IN ('THREE_TO_SIX_MONTHS', 'ONE_YEAR', 'ONE_TO_THREE_YEARS')),
    CONSTRAINT ck_ideas_audience CHECK (target_audience IN ('PERSONAL', 'TEAM', 'DIRECT_MANAGER', 'SENIOR_MANAGEMENT')),
    CONSTRAINT ck_ideas_status CHECK (status IN ('IDEA', 'UNDER_EVALUATION', 'PLANNED', 'IN_PROGRESS', 'IMPLEMENTED', 'ARCHIVED'))
);
CREATE INDEX ix_strategic_ideas_owner ON strategic_ideas (owner_id, status);

CREATE TABLE strategic_idea_tags (
    strategic_idea_id UUID        NOT NULL REFERENCES strategic_ideas (id) ON DELETE CASCADE,
    tag               VARCHAR(40) NOT NULL,
    PRIMARY KEY (strategic_idea_id, tag)
);

CREATE TABLE follow_ups (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title_enc       TEXT         NOT NULL,
    description_enc TEXT,
    team_member_id  UUID,
    project_reference VARCHAR(200),
    observation_id  UUID,
    strategic_idea_id UUID,
    priority        VARCHAR(10)  NOT NULL DEFAULT 'NORMAL',
    status          VARCHAR(25)  NOT NULL DEFAULT 'OPEN',
    original_due_date DATE,
    due_date        DATE,
    reminder_at     TIMESTAMPTZ,
    recurrence      VARCHAR(10)  NOT NULL DEFAULT 'NONE',
    remind_until_completed BOOLEAN NOT NULL DEFAULT FALSE,
    completion_notes_enc TEXT,
    completed_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_follow_ups_owner UNIQUE (id, owner_id),
    CONSTRAINT fk_follow_ups_member FOREIGN KEY (team_member_id, owner_id)
        REFERENCES team_members (id, owner_id) ON DELETE CASCADE,
    CONSTRAINT fk_follow_ups_observation FOREIGN KEY (observation_id, owner_id)
        REFERENCES observations (id, owner_id) ON DELETE SET NULL (observation_id),
    CONSTRAINT fk_follow_ups_idea FOREIGN KEY (strategic_idea_id, owner_id)
        REFERENCES strategic_ideas (id, owner_id) ON DELETE SET NULL (strategic_idea_id),
    CONSTRAINT ck_follow_ups_priority CHECK (priority IN ('NORMAL', 'HIGH', 'CRITICAL')),
    CONSTRAINT ck_follow_ups_status CHECK (status IN ('OPEN', 'IN_PROGRESS', 'WAITING_FOR_RESPONSE', 'COMPLETED', 'CANCELLED')),
    CONSTRAINT ck_follow_ups_recurrence CHECK (recurrence IN ('NONE', 'DAILY', 'WEEKDAYS', 'WEEKLY'))
);
CREATE INDEX ix_follow_ups_owner_status_due ON follow_ups (owner_id, status, due_date);
CREATE INDEX ix_follow_ups_member ON follow_ups (team_member_id);

CREATE TABLE follow_up_history (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL,
    follow_up_id    UUID         NOT NULL,
    event_type      VARCHAR(30)  NOT NULL,
    from_status     VARCHAR(25),
    to_status       VARCHAR(25),
    from_due_date   DATE,
    to_due_date     DATE,
    note_enc        TEXT,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_follow_up_history FOREIGN KEY (follow_up_id, owner_id)
        REFERENCES follow_ups (id, owner_id) ON DELETE CASCADE
);
CREATE INDEX ix_follow_up_history ON follow_up_history (follow_up_id, created_at);

CREATE TABLE notification_devices (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    installation_id VARCHAR(100) NOT NULL,
    platform        VARCHAR(10)  NOT NULL,
    push_token      VARCHAR(255),
    created_at      TIMESTAMPTZ  NOT NULL,
    last_seen_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_notification_device UNIQUE (owner_id, installation_id),
    CONSTRAINT ck_notification_platform CHECK (platform IN ('ios', 'android', 'web'))
);

CREATE TABLE achievements (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title_enc       TEXT         NOT NULL,
    description_enc TEXT         NOT NULL,
    achieved_on     DATE         NOT NULL,
    project_reference VARCHAR(200),
    problem_enc     TEXT,
    challenges_enc  TEXT,
    actions_enc     TEXT,
    team_contribution_enc TEXT,
    manager_contribution_enc TEXT,
    result_enc      TEXT,
    evidence_enc    TEXT,
    source_strategic_idea_id UUID,
    include_in_report BOOLEAN    NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_achievements_owner UNIQUE (id, owner_id),
    CONSTRAINT fk_achievements_idea FOREIGN KEY (source_strategic_idea_id, owner_id)
        REFERENCES strategic_ideas (id, owner_id) ON DELETE SET NULL (source_strategic_idea_id)
);
CREATE INDEX ix_achievements_owner_date ON achievements (owner_id, achieved_on DESC);

CREATE TABLE achievement_impact_categories (
    achievement_id  UUID        NOT NULL REFERENCES achievements (id) ON DELETE CASCADE,
    category        VARCHAR(40) NOT NULL,
    PRIMARY KEY (achievement_id, category)
);

CREATE TABLE achievement_metrics (
    achievement_id  UUID         NOT NULL REFERENCES achievements (id) ON DELETE CASCADE,
    position        INTEGER      NOT NULL,
    name            VARCHAR(120) NOT NULL,
    metric_value    VARCHAR(60)  NOT NULL,
    unit            VARCHAR(40),
    PRIMARY KEY (achievement_id, position)
);

-- Join tables reference both sides with simple FKs; the service layer verifies that both rows share an owner.
CREATE TABLE achievement_members (
    achievement_id  UUID NOT NULL REFERENCES achievements (id) ON DELETE CASCADE,
    team_member_id  UUID NOT NULL REFERENCES team_members (id) ON DELETE CASCADE,
    PRIMARY KEY (achievement_id, team_member_id)
);
CREATE INDEX ix_achievement_members_member ON achievement_members (team_member_id);

CREATE TABLE strategic_idea_achievements (
    strategic_idea_id UUID NOT NULL REFERENCES strategic_ideas (id) ON DELETE CASCADE,
    achievement_id    UUID NOT NULL REFERENCES achievements (id) ON DELETE CASCADE,
    PRIMARY KEY (strategic_idea_id, achievement_id)
);

CREATE TABLE agenda_categories (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    code            VARCHAR(40),
    name            VARCHAR(80),
    sort_order      INTEGER      NOT NULL DEFAULT 0,
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_agenda_categories_owner UNIQUE (id, owner_id),
    CONSTRAINT uq_agenda_categories_code UNIQUE (owner_id, code),
    CONSTRAINT ck_agenda_category_named CHECK (code IS NOT NULL OR name IS NOT NULL)
);

CREATE TABLE agenda_items (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    category_id     UUID         NOT NULL,
    title_enc       TEXT         NOT NULL,
    description_enc TEXT,
    priority        VARCHAR(10)  NOT NULL DEFAULT 'NORMAL',
    project_reference VARCHAR(200),
    status          VARCHAR(20)  NOT NULL DEFAULT 'IN_PROGRESS',
    relevant_date   DATE         NOT NULL,
    business_impact_enc TEXT,
    next_action_enc TEXT,
    target_date     DATE,
    include_in_report BOOLEAN    NOT NULL DEFAULT TRUE,
    follow_up_id    UUID,
    achievement_id  UUID,
    strategic_idea_id UUID,
    carried_from_id UUID,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_agenda_items_owner UNIQUE (id, owner_id),
    CONSTRAINT fk_agenda_items_category FOREIGN KEY (category_id, owner_id)
        REFERENCES agenda_categories (id, owner_id) ON DELETE RESTRICT,
    CONSTRAINT fk_agenda_items_follow_up FOREIGN KEY (follow_up_id, owner_id)
        REFERENCES follow_ups (id, owner_id) ON DELETE SET NULL (follow_up_id),
    CONSTRAINT fk_agenda_items_achievement FOREIGN KEY (achievement_id, owner_id)
        REFERENCES achievements (id, owner_id) ON DELETE SET NULL (achievement_id),
    CONSTRAINT fk_agenda_items_idea FOREIGN KEY (strategic_idea_id, owner_id)
        REFERENCES strategic_ideas (id, owner_id) ON DELETE SET NULL (strategic_idea_id),
    CONSTRAINT fk_agenda_items_carried FOREIGN KEY (carried_from_id, owner_id)
        REFERENCES agenda_items (id, owner_id) ON DELETE SET NULL (carried_from_id),
    CONSTRAINT ck_agenda_items_priority CHECK (priority IN ('NORMAL', 'HIGH', 'CRITICAL')),
    CONSTRAINT ck_agenda_items_status CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'ON_TRACK', 'AT_RISK', 'DELAYED', 'COMPLETED'))
);
CREATE INDEX ix_agenda_items_owner_date ON agenda_items (owner_id, relevant_date DESC);

CREATE TABLE reports (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    report_type     VARCHAR(40)  NOT NULL,
    title_enc       TEXT         NOT NULL,
    team_member_id  UUID,
    strategic_idea_id UUID,
    achievement_id  UUID,
    period_start    DATE,
    period_end      DATE,
    language        VARCHAR(5)   NOT NULL,
    tone            VARCHAR(30),
    variant         VARCHAR(40),
    parameters_enc  TEXT,
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    current_version INTEGER      NOT NULL DEFAULT 0,
    prompt_version  VARCHAR(60),
    ai_provider     VARCHAR(40),
    ai_model        VARCHAR(80),
    simulated       BOOLEAN      NOT NULL DEFAULT FALSE,
    warnings_enc    TEXT,
    generated_at    TIMESTAMPTZ,
    reviewed_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_reports_owner UNIQUE (id, owner_id),
    CONSTRAINT fk_reports_member FOREIGN KEY (team_member_id, owner_id)
        REFERENCES team_members (id, owner_id) ON DELETE CASCADE,
    CONSTRAINT fk_reports_idea FOREIGN KEY (strategic_idea_id, owner_id)
        REFERENCES strategic_ideas (id, owner_id) ON DELETE CASCADE,
    CONSTRAINT fk_reports_achievement FOREIGN KEY (achievement_id, owner_id)
        REFERENCES achievements (id, owner_id) ON DELETE CASCADE,
    CONSTRAINT ck_reports_status CHECK (status IN ('DRAFT', 'GENERATED', 'REVIEWED', 'ARCHIVED')),
    CONSTRAINT ck_reports_language CHECK (language IN ('tr', 'en'))
);
CREATE INDEX ix_reports_owner_type ON reports (owner_id, report_type, created_at DESC);

CREATE TABLE report_versions (
    id              UUID PRIMARY KEY,
    report_id       UUID         NOT NULL REFERENCES reports (id) ON DELETE CASCADE,
    version_number  INTEGER      NOT NULL,
    content_enc     TEXT         NOT NULL,
    origin          VARCHAR(20)  NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_report_versions UNIQUE (report_id, version_number),
    CONSTRAINT ck_report_versions_origin CHECK (origin IN ('GENERATED', 'REGENERATED', 'EDITED', 'REFINED', 'MANUAL'))
);

CREATE TABLE report_source_references (
    report_id       UUID        NOT NULL REFERENCES reports (id) ON DELETE CASCADE,
    source_type     VARCHAR(30) NOT NULL,
    source_id       UUID        NOT NULL,
    PRIMARY KEY (report_id, source_type, source_id)
);
CREATE INDEX ix_report_source_refs_source ON report_source_references (source_type, source_id);

CREATE TABLE meeting_notes (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    team_member_id  UUID,
    report_id       UUID,
    meeting_date    DATE         NOT NULL,
    title_enc       TEXT         NOT NULL,
    notes_enc       TEXT,
    employee_feedback_enc TEXT,
    manager_commitments_enc TEXT,
    agreed_actions_enc TEXT,
    source          VARCHAR(20)  NOT NULL DEFAULT 'MANUAL',
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_meeting_notes_owner UNIQUE (id, owner_id),
    CONSTRAINT fk_meeting_notes_member FOREIGN KEY (team_member_id, owner_id)
        REFERENCES team_members (id, owner_id) ON DELETE CASCADE,
    CONSTRAINT fk_meeting_notes_report FOREIGN KEY (report_id, owner_id)
        REFERENCES reports (id, owner_id) ON DELETE SET NULL (report_id),
    CONSTRAINT ck_meeting_notes_source CHECK (source IN ('MANUAL', 'SMART_CAPTURE'))
);
CREATE INDEX ix_meeting_notes_owner_date ON meeting_notes (owner_id, meeting_date DESC);

CREATE TABLE smart_capture_drafts (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    input_text_enc  TEXT         NOT NULL,
    language        VARCHAR(5)   NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    proposals_enc   TEXT,
    ai_provider     VARCHAR(40),
    ai_model        VARCHAR(80),
    prompt_version  VARCHAR(60),
    simulated       BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL,
    expires_at      TIMESTAMPTZ  NOT NULL,
    confirmed_at    TIMESTAMPTZ,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_capture_status CHECK (status IN ('PENDING_REVIEW', 'CONFIRMED', 'DISCARDED'))
);
CREATE INDEX ix_capture_drafts_owner ON smart_capture_drafts (owner_id, created_at DESC);

CREATE TABLE idempotency_records (
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    idempotency_key VARCHAR(100) NOT NULL,
    operation       VARCHAR(60)  NOT NULL,
    request_hash    VARCHAR(64)     NOT NULL,
    response_enc    TEXT,
    created_at      TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (owner_id, idempotency_key)
);

CREATE TABLE ai_usage_records (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    feature         VARCHAR(40)  NOT NULL,
    provider        VARCHAR(40),
    model           VARCHAR(80),
    input_tokens    INTEGER,
    output_tokens   INTEGER,
    estimated_cost_usd NUMERIC(12, 6),
    status          VARCHAR(20)  NOT NULL,
    latency_ms      INTEGER,
    simulated       BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_ai_usage_owner_date ON ai_usage_records (owner_id, created_at DESC);

CREATE TABLE audit_events (
    id              UUID PRIMARY KEY,
    owner_id        UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    event_type      VARCHAR(60)  NOT NULL,
    resource_type   VARCHAR(40),
    resource_id     UUID,
    created_at      TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_audit_events_owner ON audit_events (owner_id, created_at DESC);
