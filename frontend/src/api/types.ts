// Types mirror the Spring Boot JSON (entities + service maps). Enums travel as their names.

export type TeamRole = 'ADMIN' | 'MEMBER';
export type WorkspaceRole = 'ADMIN' | 'MEMBER';
export type PlatformType = 'GITHUB' | 'GITLAB';
export type InviteStatus = 'PENDING' | 'ACCEPTED' | 'EXPIRED' | 'REVOKED';
export type DocStatus = 'NO_DOC' | 'GENERATING_DOC' | 'AWAITING_DOC_REVIEW' | 'READY' | 'DOC_OUTDATED';
export type DocType = 'OVERVIEW' | 'CODE_STRUCTURE' | 'DESIGN' | 'FUNCTIONAL_SPEC';
export type DocApproveAction = 'PR' | 'COMMIT';
export type DocManagedBy = 'BOT' | 'SELF';
export type DraftSource = 'GENERATE' | 'SYNC' | 'MANUAL_EDIT';
export type DraftStatus = 'OPEN' | 'IN_REVIEW' | 'CHANGES_REQUESTED' | 'REJECTED' | 'APPROVED' | 'COMMITTED';
export type DraftFileAction = 'CREATE' | 'UPDATE' | 'DELETE';
export type RevisionChangeType =
  | 'AI_GENERATED' | 'USER_EDIT' | 'AI_INSTRUCTION' | 'GAP_ANSWER' | 'REGENERATE' | 'SYNC_UPDATE' | 'ROLLBACK';
export type GapType = 'DOUBT' | 'MISSING_REPO' | 'UNCLEAR';
export type GapStatus = 'OPEN' | 'ANSWERED' | 'DISMISSED';
export type ChatRole = 'USER' | 'ASSISTANT';
export type SyncScope = 'ALL' | 'SELECTED';
export type SyncStatus = 'RUNNING' | 'AWAITING_REVIEW' | 'DONE' | 'FAILED';
export type SyncRepoResult = 'PENDING' | 'UP_TO_DATE' | 'SHA_BUMPED' | 'DRAFTED' | 'APPROVED' | 'FAILED' | 'SKIPPED';
export type ReviewMode = 'QUICK' | 'FULL';
export type ReviewStatus = 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED';
export type RiskLevel = 'LOW' | 'MEDIUM' | 'HIGH';
export type Severity = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
export type FindingCategory = 'BUG' | 'SECURITY' | 'ARCHITECTURE' | 'CROSS_REPO' | 'PERFORMANCE' | 'STYLE' | 'SPEC';
export type Feedback = 'UP' | 'DOWN';
export type JobStatus = 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED';

export interface User {
  id: number;
  name: string | null;
  email: string | null;
  avatarUrl: string | null;
  systemAdmin: boolean;
}

export interface Me {
  user: User;
  login: string;
  systemAdmin: boolean;
  teams: { id: number; name: string; role: TeamRole }[];
  connections: { platformId: number; login: string; status: string }[];
}

export interface LoginOption {
  id: number;
  name: string;
  type: PlatformType;
}

export interface Platform {
  id: number;
  type: PlatformType;
  name: string;
  webUrl: string;
  apiUrl: string;
  oauthClientId: string;
  oauthScopes: string;
  loginEnabled: boolean;
  enabled: boolean;
}

export interface PlatformRequest {
  type: PlatformType;
  name: string;
  webUrl: string;
  apiUrl: string;
  oauthClientId: string;
  oauthClientSecret: string | null;
  oauthScopes: string;
  loginEnabled: boolean;
  enabled: boolean;
}

export interface Team {
  id: number;
  name: string;
  createdBy: number;
  createdAt: string;
}

export interface TeamMemberView {
  userId: number;
  name: string | null;
  avatarUrl: string | null;
  role: TeamRole;
  logins: string[];
}

export interface TeamInvite {
  id: number;
  teamId: number;
  platformId: number;
  login: string;
  role: TeamRole;
  status: InviteStatus;
  expiresAt: string;
  createdAt: string;
}

export interface TeamDetail {
  team: Team;
  myRole: TeamRole;
  members: TeamMemberView[];
  invites: TeamInvite[];
}

export interface AuditLog {
  id: number;
  teamId: number;
  userId: number | null;
  action: string;
  targetType: string;
  targetId: number | null;
  details: Record<string, unknown> | null;
  createdAt: string;
}

export interface Workspace {
  id: number;
  teamId: number;
  name: string;
  description: string | null;
  createdAt: string;
}

export interface WorkspaceSummary {
  workspace: Workspace;
  myRole: WorkspaceRole;
  repoCount: number;
}

export interface WorkspaceMemberView {
  userId: number;
  name: string | null;
  avatarUrl: string | null;
  role: WorkspaceRole;
  viaTeamAdmin: boolean;
}

export interface CodeRepo {
  id: number;
  workspaceId: number;
  platformId: number;
  fullName: string;
  defaultBranch: string;
  language: string | null;
  docBranch: string | null;
  docPath: string;
  docApproveAction: DocApproveAction;
  docManagedBy: DocManagedBy;
  docStatus: DocStatus;
  docSyncedSha: string | null;
  docCommitSha: string | null;
  headSha: string | null;
}

export interface DocDraft {
  id: number;
  repoId: number;
  createdBy: number;
  source: DraftSource;
  status: DraftStatus;
  currentRev: number;
  submittedAt: string | null;
  reviewNote: string | null;
  commitRef: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface WorkspaceDetail {
  workspace: Workspace;
  myRole: WorkspaceRole;
  members: WorkspaceMemberView[];
  repos: CodeRepo[];
  drafts: DocDraft[];
}

export interface ScmRepo {
  externalId: string;
  fullName: string;
  defaultBranch: string;
  language: string | null;
  canPush: boolean;
  isPrivate: boolean;
}

export interface SyncRun {
  id: number;
  workspaceId: number;
  scope: SyncScope;
  status: SyncStatus;
  createdAt: string;
  finishedAt: string | null;
}

export interface SyncRunRepo {
  id: number;
  repoId: number;
  fromSha: string | null;
  toSha: string | null;
  result: SyncRepoResult;
  archChanges: Record<string, unknown> | null;
  error: string | null;
}

export interface SyncHistoryItem {
  run: SyncRun;
  repos: SyncRunRepo[];
}

export interface Job {
  id: number;
  type: string;
  status: JobStatus;
  progress: number | null;
  message: string | null;
  error: string | null;
  createdBy: number;
}

export interface RepoDetail {
  repo: CodeRepo;
  canAdmin: boolean;
  activeDraft: DocDraft | null;
  recentDrafts: DocDraft[];
}

export interface PullRequest {
  number: number;
  title: string;
  author: string;
  baseRef: string;
  headRef: string;
  headSha: string;
  url: string;
  updatedAt: string;
  draft: boolean;
}

export interface DesignDoc {
  id: number;
  repoId: number;
  path: string;
  docType: DocType;
  title: string;
  covers: string[];
  relatedPaths: string[];
  syncedSha: string | null;
  docCommitSha: string | null;
}

export interface DocGap {
  id: number;
  repoId: number;
  draftId: number | null;
  docPath: string;
  type: GapType;
  question: string;
  answer: string | null;
  status: GapStatus;
  createdAt: string;
}

export interface DocChatMessage {
  id: number;
  role: ChatRole;
  content: string;
  createdAt: string;
}

export interface KitFile {
  path: string;
  description: string;
  content: string;
}

export interface DraftFile {
  path: string;
  action: DraftFileAction;
  content: string | null;
  rev?: number;
}

export interface DraftRevision {
  id: number;
  rev: number;
  changeType: RevisionChangeType;
  instruction: string | null;
  changedPaths: string[];
  createdBy: number;
  createdAt: string;
}

export interface DraftComment {
  id: number;
  rev: number;
  docPath: string;
  anchor: string | null;
  authorId: number;
  content: string;
  resolved: boolean;
  createdAt: string;
}

export interface DraftView {
  draft: DocDraft;
  repo: { id: number; fullName: string; docBranch: string; docPath: string; approveAction: DocApproveAction };
  files: DraftFile[];
  committedPaths: string[];
  revisions: DraftRevision[];
  comments: DraftComment[];
  gaps: DocGap[];
  canApprove: boolean;
}

export interface Proposal {
  path: string;
  before: string | null;
  after: string | null;
  delete: boolean;
}

export interface ProposalResult {
  summary: string | null;
  files: Proposal[];
}

export interface ValidationResult {
  errors: string[];
  warnings: string[];
}

export interface Review {
  id: number;
  repoId: number;
  requestedBy: number;
  prNumber: number;
  prTitle: string | null;
  baseSha: string | null;
  headSha: string | null;
  mode: ReviewMode;
  docSynced: boolean | null;
  riskLevel: RiskLevel | null;
  status: ReviewStatus;
  summary: string | null;
  crossRepoWarnings: { message: string; type: string }[] | null;
  docsUsed: { path: string; fromDraft: boolean }[] | null;
  model: string | null;
  tokensUsed: number | null;
  durationMs: number | null;
  error: string | null;
  createdAt: string;
}

export interface Evidence {
  file: string;
  line: number | null;
  snippet: string;
  verified: boolean;
}

export interface Finding {
  id: number;
  reviewId: number;
  filePath: string;
  startLine: number;
  endLine: number | null;
  severity: Severity;
  category: FindingCategory;
  message: string;
  suggestion: string | null;
  evidence: Evidence[] | null;
  confidence: number | null;
  inDiff: boolean;
  posted: boolean;
  feedback: Feedback | null;
}

export interface ReviewDetail {
  review: Review;
  repo: { id: number; fullName: string };
  findings: Finding[];
}

export interface Notification {
  id: number;
  type: string;
  title: string;
  message: string | null;
  link: string | null;
  read: boolean;
  createdAt: string;
}
