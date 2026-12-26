-- =====================================================================
-- AI PR Reviewer - initial schema
-- Enum columns are SMALLINT codes; see the COMMENT ON COLUMN lines at the
-- end and the matching Java enums in com.aireviewer.common.enums.
-- No customer source code is stored anywhere in this schema.
-- =====================================================================

-- 1. USERS -------------------------------------------------------------
CREATE TABLE users (
    id               BIGSERIAL PRIMARY KEY,
    name             VARCHAR(200),
    email            VARCHAR(200),
    avatar_url       VARCHAR(500),
    is_system_admin  BOOLEAN     NOT NULL DEFAULT false,
    status           SMALLINT    NOT NULL DEFAULT 1 CHECK (status BETWEEN 1 AND 2),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_login_at    TIMESTAMPTZ
);

-- 2. PLATFORMS (admin console) ----------------------------------------
CREATE TABLE platforms (
    id                       BIGSERIAL PRIMARY KEY,
    type                     SMALLINT     NOT NULL CHECK (type BETWEEN 1 AND 2),
    name                     VARCHAR(100) NOT NULL UNIQUE,
    web_url                  VARCHAR(200) NOT NULL,
    api_url                  VARCHAR(200) NOT NULL,
    oauth_client_id          VARCHAR(200) NOT NULL,
    oauth_client_secret_enc  BYTEA        NOT NULL,
    oauth_scopes             VARCHAR(300) NOT NULL DEFAULT 'read:user,user:email,repo',
    login_enabled            BOOLEAN      NOT NULL DEFAULT true,
    enabled                  BOOLEAN      NOT NULL DEFAULT true,
    created_by               BIGINT       REFERENCES users(id) ON DELETE SET NULL,
    created_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (type, api_url)
);

-- 3. USER CONNECTIONS -------------------------------------------------
CREATE TABLE user_connections (
    id                BIGSERIAL PRIMARY KEY,
    user_id           BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    platform_id       BIGINT       NOT NULL REFERENCES platforms(id) ON DELETE CASCADE,
    external_user_id  VARCHAR(64)  NOT NULL,
    login             VARCHAR(100) NOT NULL,
    access_token_enc  BYTEA        NOT NULL,
    status            SMALLINT     NOT NULL DEFAULT 1 CHECK (status BETWEEN 1 AND 2),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (platform_id, external_user_id),
    UNIQUE (user_id, platform_id)
);

-- 4. TEAMS ------------------------------------------------------------
CREATE TABLE teams (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    created_by  BIGINT       NOT NULL REFERENCES users(id),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 5. TEAM MEMBERS -----------------------------------------------------
CREATE TABLE team_members (
    id         BIGSERIAL PRIMARY KEY,
    team_id    BIGINT      NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    user_id    BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role       SMALLINT    NOT NULL CHECK (role BETWEEN 1 AND 2),
    joined_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (team_id, user_id)
);
CREATE INDEX idx_team_members_user ON team_members (user_id);

-- 6. TEAM INVITES -----------------------------------------------------
CREATE TABLE team_invites (
    id           BIGSERIAL PRIMARY KEY,
    team_id      BIGINT       NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    platform_id  BIGINT       NOT NULL REFERENCES platforms(id) ON DELETE CASCADE,
    login        VARCHAR(100) NOT NULL,
    role         SMALLINT     NOT NULL DEFAULT 2 CHECK (role BETWEEN 1 AND 2),
    token_hash   VARCHAR(64)  NOT NULL UNIQUE,
    invited_by   BIGINT       NOT NULL REFERENCES users(id),
    status       SMALLINT     NOT NULL DEFAULT 1 CHECK (status BETWEEN 1 AND 4),
    expires_at   TIMESTAMPTZ  NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_invite_pending ON team_invites (team_id, platform_id, lower(login)) WHERE status = 1;

-- 7. WORKSPACES -------------------------------------------------------
CREATE TABLE workspaces (
    id           BIGSERIAL PRIMARY KEY,
    team_id      BIGINT       NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    name         VARCHAR(100) NOT NULL,
    description  VARCHAR(500),
    created_by   BIGINT       NOT NULL REFERENCES users(id),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (team_id, name)
);

-- 8. WORKSPACE MEMBERS (only needed for team MEMBERs; team ADMINs are admin everywhere)
CREATE TABLE workspace_members (
    id            BIGSERIAL PRIMARY KEY,
    workspace_id  BIGINT      NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    user_id       BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role          SMALLINT    NOT NULL CHECK (role BETWEEN 1 AND 2),
    added_by      BIGINT      REFERENCES users(id) ON DELETE SET NULL,
    added_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (workspace_id, user_id)
);
CREATE INDEX idx_ws_members_user ON workspace_members (user_id);

-- 9. REPOS ------------------------------------------------------------
CREATE TABLE repos (
    id                  BIGSERIAL PRIMARY KEY,
    workspace_id        BIGINT       NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    platform_id         BIGINT       NOT NULL REFERENCES platforms(id),
    connection_id       BIGINT       REFERENCES user_connections(id) ON DELETE SET NULL,
    added_by            BIGINT       NOT NULL REFERENCES users(id),
    external_repo_id    VARCHAR(64)  NOT NULL,
    full_name           VARCHAR(200) NOT NULL,
    default_branch      VARCHAR(100) NOT NULL,
    language            VARCHAR(30),
    doc_branch          VARCHAR(100),
    doc_path            VARCHAR(200) NOT NULL DEFAULT 'docs/design/',
    doc_approve_action  SMALLINT     NOT NULL DEFAULT 1 CHECK (doc_approve_action BETWEEN 1 AND 2),
    doc_managed_by      SMALLINT     NOT NULL DEFAULT 1 CHECK (doc_managed_by BETWEEN 1 AND 2),
    doc_status          SMALLINT     NOT NULL DEFAULT 1 CHECK (doc_status BETWEEN 1 AND 5),
    doc_synced_sha      VARCHAR(40),
    doc_commit_sha      VARCHAR(40),
    head_sha            VARCHAR(40),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (workspace_id, platform_id, external_repo_id)
);
CREATE INDEX idx_repos_platform_ext ON repos (platform_id, external_repo_id);

-- 10. DESIGN DOCS (index card per committed doc file; content stays in GitHub)
CREATE TABLE design_docs (
    id              BIGSERIAL PRIMARY KEY,
    repo_id         BIGINT       NOT NULL REFERENCES repos(id) ON DELETE CASCADE,
    path            VARCHAR(300) NOT NULL,
    doc_type        SMALLINT     NOT NULL CHECK (doc_type BETWEEN 1 AND 4),
    title           VARCHAR(200) NOT NULL,
    covers          TEXT[]       NOT NULL DEFAULT '{}',
    related_paths   TEXT[]       NOT NULL DEFAULT '{}',
    front_matter    JSONB,
    synced_sha      VARCHAR(40),
    doc_commit_sha  VARCHAR(40),
    approved_by     BIGINT       REFERENCES users(id) ON DELETE SET NULL,
    approved_at     TIMESTAMPTZ,
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (repo_id, path)
);
CREATE INDEX idx_docs_repo_type ON design_docs (repo_id, doc_type);
CREATE INDEX idx_docs_front_matter ON design_docs USING GIN (front_matter);

-- 11. DOC DRAFTS ------------------------------------------------------
CREATE TABLE doc_drafts (
    id                   BIGSERIAL PRIMARY KEY,
    repo_id              BIGINT       NOT NULL REFERENCES repos(id) ON DELETE CASCADE,
    created_by           BIGINT       NOT NULL REFERENCES users(id),
    source               SMALLINT     NOT NULL CHECK (source BETWEEN 1 AND 3),
    status               SMALLINT     NOT NULL DEFAULT 1 CHECK (status BETWEEN 1 AND 6),
    current_rev          INT          NOT NULL DEFAULT 0,
    base_doc_commit_sha  VARCHAR(40),
    submitted_at         TIMESTAMPTZ,
    reviewed_by          BIGINT       REFERENCES users(id) ON DELETE SET NULL,
    reviewed_at          TIMESTAMPTZ,
    review_note          VARCHAR(1000),
    commit_ref           VARCHAR(300),
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_active_draft ON doc_drafts (repo_id) WHERE status IN (1, 2, 3);

-- 12. DOC DRAFT REVISIONS --------------------------------------------
CREATE TABLE doc_draft_revisions (
    id             BIGSERIAL PRIMARY KEY,
    draft_id       BIGINT      NOT NULL REFERENCES doc_drafts(id) ON DELETE CASCADE,
    rev            INT         NOT NULL,
    change_type    SMALLINT    NOT NULL CHECK (change_type BETWEEN 1 AND 7),
    instruction    TEXT,
    changed_paths  TEXT[]      NOT NULL DEFAULT '{}',
    created_by     BIGINT      REFERENCES users(id) ON DELETE SET NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (draft_id, rev)
);

-- 13. DOC DRAFT FILES (draft content lives here until it is committed) -
CREATE TABLE doc_draft_files (
    id        BIGSERIAL PRIMARY KEY,
    draft_id  BIGINT       NOT NULL REFERENCES doc_drafts(id) ON DELETE CASCADE,
    rev       INT          NOT NULL,
    path      VARCHAR(300) NOT NULL,
    action    SMALLINT     NOT NULL CHECK (action BETWEEN 1 AND 3),
    content   TEXT,
    UNIQUE (draft_id, rev, path)
);

-- 14. DOC DRAFT COMMENTS (admin review discussion) ---------------------
CREATE TABLE doc_draft_comments (
    id          BIGSERIAL PRIMARY KEY,
    draft_id    BIGINT       NOT NULL REFERENCES doc_drafts(id) ON DELETE CASCADE,
    rev         INT          NOT NULL,
    doc_path    VARCHAR(300) NOT NULL,
    anchor      VARCHAR(300),
    author_id   BIGINT       NOT NULL REFERENCES users(id),
    content     TEXT         NOT NULL,
    resolved    BOOLEAN      NOT NULL DEFAULT false,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_draft_comments ON doc_draft_comments (draft_id, resolved);

-- 15. DOC GAPS (AI doubts / missing repos) -----------------------------
CREATE TABLE doc_gaps (
    id           BIGSERIAL PRIMARY KEY,
    repo_id      BIGINT       NOT NULL REFERENCES repos(id) ON DELETE CASCADE,
    draft_id     BIGINT       REFERENCES doc_drafts(id) ON DELETE SET NULL,
    doc_path     VARCHAR(300),
    type         SMALLINT     NOT NULL CHECK (type BETWEEN 1 AND 3),
    question     TEXT         NOT NULL,
    context      JSONB,
    answer       TEXT,
    status       SMALLINT     NOT NULL DEFAULT 1 CHECK (status BETWEEN 1 AND 3),
    answered_by  BIGINT       REFERENCES users(id) ON DELETE SET NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    answered_at  TIMESTAMPTZ
);
CREATE INDEX idx_gaps_repo_status ON doc_gaps (repo_id, status);

-- 16. DOC CHAT ----------------------------------------------------------
CREATE TABLE doc_chat_messages (
    id          BIGSERIAL PRIMARY KEY,
    repo_id     BIGINT      NOT NULL REFERENCES repos(id) ON DELETE CASCADE,
    user_id     BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role        SMALLINT    NOT NULL CHECK (role BETWEEN 1 AND 2),
    content     TEXT        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_chat_repo_user ON doc_chat_messages (repo_id, user_id, created_at);

-- 17. SYNC RUNS ---------------------------------------------------------
CREATE TABLE sync_runs (
    id            BIGSERIAL PRIMARY KEY,
    workspace_id  BIGINT      NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    triggered_by  BIGINT      NOT NULL REFERENCES users(id),
    scope         SMALLINT    NOT NULL CHECK (scope BETWEEN 1 AND 2),
    status        SMALLINT    NOT NULL DEFAULT 1 CHECK (status BETWEEN 1 AND 4),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at   TIMESTAMPTZ
);
CREATE INDEX idx_sync_runs_ws ON sync_runs (workspace_id, created_at DESC);

-- 18. SYNC RUN REPOS ----------------------------------------------------
CREATE TABLE sync_run_repos (
    id            BIGSERIAL PRIMARY KEY,
    sync_run_id   BIGINT      NOT NULL REFERENCES sync_runs(id) ON DELETE CASCADE,
    repo_id       BIGINT      NOT NULL REFERENCES repos(id) ON DELETE CASCADE,
    from_sha      VARCHAR(40),
    to_sha        VARCHAR(40),
    result        SMALLINT    NOT NULL DEFAULT 1 CHECK (result BETWEEN 1 AND 7),
    arch_changes  JSONB,
    error         TEXT,
    UNIQUE (sync_run_id, repo_id)
);

-- 19. REVIEWS -----------------------------------------------------------
CREATE TABLE reviews (
    id                   BIGSERIAL PRIMARY KEY,
    repo_id              BIGINT       NOT NULL REFERENCES repos(id) ON DELETE CASCADE,
    requested_by         BIGINT       NOT NULL REFERENCES users(id),
    pr_number            INT          NOT NULL,
    pr_title             VARCHAR(300),
    base_sha             VARCHAR(40)  NOT NULL,
    head_sha             VARCHAR(40)  NOT NULL,
    mode                 SMALLINT     NOT NULL CHECK (mode BETWEEN 1 AND 2),
    doc_sha              VARCHAR(40),
    doc_branch           VARCHAR(100),
    doc_synced           BOOLEAN,
    risk_level           SMALLINT     CHECK (risk_level BETWEEN 1 AND 3),
    status               SMALLINT     NOT NULL DEFAULT 1 CHECK (status BETWEEN 1 AND 4),
    summary              TEXT,
    cross_repo_warnings  JSONB,
    docs_used            JSONB,
    model                VARCHAR(50),
    tokens_used          INT,
    duration_ms          INT,
    error                TEXT,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    finished_at          TIMESTAMPTZ
);
CREATE INDEX idx_reviews_repo_pr ON reviews (repo_id, pr_number, created_at DESC);

-- 20. FINDINGS ----------------------------------------------------------
CREATE TABLE findings (
    id                 BIGSERIAL PRIMARY KEY,
    review_id          BIGINT       NOT NULL REFERENCES reviews(id) ON DELETE CASCADE,
    file_path          VARCHAR(300) NOT NULL,
    start_line         INT          NOT NULL,
    end_line           INT,
    severity           SMALLINT     NOT NULL CHECK (severity BETWEEN 1 AND 4),
    category           SMALLINT     NOT NULL CHECK (category BETWEEN 1 AND 7),
    message            TEXT         NOT NULL,
    suggestion         TEXT,
    evidence           JSONB        NOT NULL,
    confidence         NUMERIC(3,2) NOT NULL CHECK (confidence BETWEEN 0 AND 1),
    in_diff            BOOLEAN      NOT NULL DEFAULT false,
    posted             BOOLEAN      NOT NULL DEFAULT false,
    posted_comment_id  VARCHAR(64),
    feedback           SMALLINT     CHECK (feedback BETWEEN 1 AND 2),
    feedback_by        BIGINT       REFERENCES users(id) ON DELETE SET NULL
);
CREATE INDEX idx_findings_review ON findings (review_id);

-- 21. JOBS --------------------------------------------------------------
CREATE TABLE jobs (
    id           BIGSERIAL PRIMARY KEY,
    type         SMALLINT     NOT NULL CHECK (type BETWEEN 1 AND 4),
    target_type  SMALLINT     NOT NULL CHECK (target_type BETWEEN 1 AND 9),
    target_id    BIGINT       NOT NULL,
    status       SMALLINT     NOT NULL DEFAULT 1 CHECK (status BETWEEN 1 AND 4),
    progress     SMALLINT     NOT NULL DEFAULT 0 CHECK (progress BETWEEN 0 AND 100),
    message      VARCHAR(300),
    error        TEXT,
    created_by   BIGINT       REFERENCES users(id) ON DELETE SET NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    started_at   TIMESTAMPTZ,
    finished_at  TIMESTAMPTZ
);
CREATE INDEX idx_jobs_target ON jobs (target_type, target_id);
CREATE UNIQUE INDEX uq_jobs_active ON jobs (type, target_type, target_id) WHERE status IN (1, 2);

-- 22. AUDIT LOG (append-only) -------------------------------------------
CREATE TABLE audit_log (
    id           BIGSERIAL PRIMARY KEY,
    team_id      BIGINT      REFERENCES teams(id) ON DELETE CASCADE,
    user_id      BIGINT      REFERENCES users(id) ON DELETE SET NULL,
    action       SMALLINT    NOT NULL CHECK (action IN (
                     1,2,3,4, 10,11,12,13,14,15,16, 20,21,22,23,24,25,
                     30,31,32,33, 40,41,42,43,44,45,46,47,48, 50,51, 60,61,62)),
    target_type  SMALLINT    CHECK (target_type BETWEEN 1 AND 9),
    target_id    BIGINT,
    details      JSONB,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_team_time ON audit_log (team_id, created_at DESC);

-- 23. NOTIFICATIONS (in-app) ---------------------------------------------
CREATE TABLE notifications (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type        SMALLINT     NOT NULL CHECK (type BETWEEN 1 AND 8),
    title       VARCHAR(200) NOT NULL,
    message     VARCHAR(1000),
    link        VARCHAR(300),
    is_read     BOOLEAN      NOT NULL DEFAULT false,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_notifications_user ON notifications (user_id, is_read, created_at DESC);

-- ENUM CODE DOCUMENTATION -------------------------------------------------
COMMENT ON COLUMN users.status                 IS 'UserStatus: 1 ACTIVE, 2 DISABLED';
COMMENT ON COLUMN platforms.type               IS 'PlatformType: 1 GITHUB, 2 GITLAB(reserved)';
COMMENT ON COLUMN user_connections.status      IS 'ConnectionStatus: 1 ACTIVE, 2 REVOKED';
COMMENT ON COLUMN team_members.role            IS 'TeamRole: 1 ADMIN, 2 MEMBER';
COMMENT ON COLUMN team_invites.role            IS 'TeamRole: 1 ADMIN, 2 MEMBER';
COMMENT ON COLUMN team_invites.status          IS 'InviteStatus: 1 PENDING, 2 ACCEPTED, 3 EXPIRED, 4 REVOKED';
COMMENT ON COLUMN workspace_members.role       IS 'WorkspaceRole: 1 ADMIN, 2 MEMBER';
COMMENT ON COLUMN repos.doc_approve_action     IS 'DocApproveAction: 1 PR, 2 COMMIT';
COMMENT ON COLUMN repos.doc_managed_by         IS 'DocManagedBy: 1 BOT, 2 SELF';
COMMENT ON COLUMN repos.doc_status             IS 'DocStatus: 1 NO_DOC, 2 GENERATING_DOC, 3 AWAITING_DOC_REVIEW, 4 READY, 5 DOC_OUTDATED';
COMMENT ON COLUMN design_docs.doc_type         IS 'DocType: 1 OVERVIEW, 2 CODE_STRUCTURE, 3 DESIGN, 4 FUNCTIONAL_SPEC';
COMMENT ON COLUMN doc_drafts.source            IS 'DraftSource: 1 GENERATE, 2 SYNC, 3 MANUAL_EDIT';
COMMENT ON COLUMN doc_drafts.status            IS 'DraftStatus: 1 OPEN, 2 IN_REVIEW, 3 CHANGES_REQUESTED, 4 REJECTED, 5 APPROVED, 6 COMMITTED';
COMMENT ON COLUMN doc_draft_revisions.change_type IS 'RevisionChangeType: 1 AI_GENERATED, 2 USER_EDIT, 3 AI_INSTRUCTION, 4 GAP_ANSWER, 5 REGENERATE, 6 SYNC_UPDATE, 7 ROLLBACK';
COMMENT ON COLUMN doc_draft_files.action       IS 'DraftFileAction: 1 CREATE, 2 UPDATE, 3 DELETE';
COMMENT ON COLUMN doc_gaps.type                IS 'GapType: 1 DOUBT, 2 MISSING_REPO, 3 UNCLEAR';
COMMENT ON COLUMN doc_gaps.status              IS 'GapStatus: 1 OPEN, 2 ANSWERED, 3 DISMISSED';
COMMENT ON COLUMN doc_chat_messages.role       IS 'ChatRole: 1 USER, 2 ASSISTANT';
COMMENT ON COLUMN sync_runs.scope              IS 'SyncScope: 1 ALL, 2 SELECTED';
COMMENT ON COLUMN sync_runs.status             IS 'SyncStatus: 1 RUNNING, 2 AWAITING_REVIEW, 3 DONE, 4 FAILED';
COMMENT ON COLUMN sync_run_repos.result        IS 'SyncRepoResult: 1 PENDING, 2 UP_TO_DATE, 3 SHA_BUMPED, 4 DRAFTED, 5 APPROVED, 6 FAILED, 7 SKIPPED';
COMMENT ON COLUMN reviews.mode                 IS 'ReviewMode: 1 QUICK, 2 FULL';
COMMENT ON COLUMN reviews.risk_level           IS 'RiskLevel: 1 LOW, 2 MEDIUM, 3 HIGH';
COMMENT ON COLUMN reviews.status               IS 'ReviewStatus: 1 QUEUED, 2 RUNNING, 3 DONE, 4 FAILED';
COMMENT ON COLUMN findings.severity            IS 'Severity: 1 LOW, 2 MEDIUM, 3 HIGH, 4 CRITICAL';
COMMENT ON COLUMN findings.category            IS 'FindingCategory: 1 BUG, 2 SECURITY, 3 ARCHITECTURE, 4 CROSS_REPO, 5 PERFORMANCE, 6 STYLE, 7 SPEC';
COMMENT ON COLUMN findings.feedback            IS 'Feedback: 1 UP, 2 DOWN';
COMMENT ON COLUMN jobs.type                    IS 'JobType: 1 DOC_GENERATE, 2 SYNC, 3 REVIEW, 4 DOC_COMMIT';
COMMENT ON COLUMN jobs.target_type             IS 'TargetType: 1 PLATFORM, 2 TEAM, 3 WORKSPACE, 4 REPO, 5 DOC, 6 SYNC_RUN, 7 REVIEW, 8 MEMBER, 9 DRAFT';
COMMENT ON COLUMN jobs.status                  IS 'JobStatus: 1 QUEUED, 2 RUNNING, 3 DONE, 4 FAILED';
COMMENT ON COLUMN audit_log.action             IS 'AuditAction: see com.aireviewer.common.enums.AuditAction (blocks of 10 per area)';
COMMENT ON COLUMN audit_log.target_type        IS 'TargetType: 1 PLATFORM, 2 TEAM, 3 WORKSPACE, 4 REPO, 5 DOC, 6 SYNC_RUN, 7 REVIEW, 8 MEMBER, 9 DRAFT';
COMMENT ON COLUMN notifications.type           IS 'NotificationType: 1 DRAFT_SUBMITTED, 2 CHANGES_REQUESTED, 3 DRAFT_REJECTED, 4 DRAFT_COMMITTED, 5 TEAM_INVITE, 6 SYNC_DONE, 7 REVIEW_DONE, 8 DRAFT_READY';
