import { http } from './client';
import type * as T from './types';

const enc = encodeURIComponent;

export const api = {
  // session
  loginOptions: () => http.get<T.LoginOption[]>('/api/public/platforms'),
  me: () => http.get<T.Me>('/api/me'),
  job: (id: number) => http.get<T.Job>(`/api/jobs/${id}`),
  notifications: () => http.get<T.Notification[]>('/api/notifications'),
  markRead: (id: number) => http.post<void>(`/api/notifications/${id}/read`),
  markAllRead: () => http.post<void>('/api/notifications/read-all'),

  // admin
  platforms: () => http.get<T.Platform[]>('/api/admin/platforms'),
  createPlatform: (req: T.PlatformRequest) => http.post<T.Platform>('/api/admin/platforms', req),
  updatePlatform: (id: number, req: T.PlatformRequest) => http.put<T.Platform>(`/api/admin/platforms/${id}`, req),

  // team
  team: (id: number) => http.get<T.TeamDetail>(`/api/teams/${id}`),
  renameTeam: (id: number, name: string) => http.put<T.Team>(`/api/teams/${id}`, { name }),
  changeTeamRole: (teamId: number, userId: number, role: T.TeamRole) => http.put<void>(`/api/teams/${teamId}/members/${userId}`, { role }),
  removeTeamMember: (teamId: number, userId: number) => http.del<void>(`/api/teams/${teamId}/members/${userId}`),
  invite: (teamId: number, login: string, role: T.TeamRole) =>
    http.post<{ invite: T.TeamInvite; acceptPath: string }>(`/api/teams/${teamId}/invites`, { login, role }),
  revokeInvite: (teamId: number, inviteId: number) => http.del<void>(`/api/teams/${teamId}/invites/${inviteId}`),
  acceptInvite: (token: string) => http.post<{ teamId: number }>(`/api/invites/${enc(token)}/accept`),
  audit: (teamId: number, page = 0) => http.get<T.AuditLog[]>(`/api/teams/${teamId}/audit?page=${page}`),
  workspaces: (teamId: number) => http.get<T.WorkspaceSummary[]>(`/api/teams/${teamId}/workspaces`),
  createWorkspace: (teamId: number, name: string, description?: string) =>
    http.post<T.Workspace>(`/api/teams/${teamId}/workspaces`, { name, description }),

  // workspace
  workspace: (id: number) => http.get<T.WorkspaceDetail>(`/api/workspaces/${id}`),
  updateWorkspace: (id: number, name: string, description: string) => http.put<T.Workspace>(`/api/workspaces/${id}`, { name, description }),
  deleteWorkspace: (id: number) => http.del<void>(`/api/workspaces/${id}`),
  addWorkspaceMember: (id: number, userId: number, role: T.WorkspaceRole) => http.post<void>(`/api/workspaces/${id}/members`, { userId, role }),
  removeWorkspaceMember: (id: number, userId: number) => http.del<void>(`/api/workspaces/${id}/members/${userId}`),
  availableRepos: (id: number) => http.get<T.ScmRepo[]>(`/api/workspaces/${id}/available-repos`),
  addRepo: (id: number, fullName: string) => http.post<T.CodeRepo>(`/api/workspaces/${id}/repos`, { fullName }),
  startSync: (id: number, repoIds: number[]) => http.post<{ syncRun: T.SyncRun; job: T.Job }>(`/api/workspaces/${id}/sync`, { repoIds }),
  syncHistory: (id: number) => http.get<T.SyncHistoryItem[]>(`/api/workspaces/${id}/sync`),

  // repo
  repo: (id: number) => http.get<T.RepoDetail>(`/api/repos/${id}`),
  removeRepo: (id: number) => http.del<void>(`/api/repos/${id}`),
  repoSettings: (id: number, s: { docBranch: string; docPath: string; approveAction: T.DocApproveAction; managedBy: T.DocManagedBy }) =>
    http.put<T.CodeRepo>(`/api/repos/${id}/settings`, s),
  reconnect: (id: number) => http.post<T.CodeRepo>(`/api/repos/${id}/reconnect`),
  pulls: (id: number) => http.get<T.PullRequest[]>(`/api/repos/${id}/pulls`),
  pullReviews: (id: number, pr: number) => http.get<T.Review[]>(`/api/repos/${id}/pulls/${pr}/reviews`),
  requestReview: (id: number, pr: number, mode: T.ReviewMode, syncFirst: boolean) =>
    http.post<{ review: T.Review; job: T.Job; docsOutdated: boolean }>(`/api/repos/${id}/pulls/${pr}/reviews`, { mode, syncFirst }),
  docs: (id: number) => http.get<T.DesignDoc[]>(`/api/repos/${id}/docs`),
  docContent: (id: number, path: string) => http.get<{ path: string; content: string }>(`/api/repos/${id}/docs/content?path=${enc(path)}`),
  refreshDocs: (id: number) => http.post<T.DesignDoc[]>(`/api/repos/${id}/docs/refresh`),
  generateDocs: (id: number) => http.post<T.Job>(`/api/repos/${id}/docs/generate`),
  startDraft: (id: number) => http.post<T.DocDraft>(`/api/repos/${id}/docs/drafts`),
  gaps: (id: number) => http.get<T.DocGap[]>(`/api/repos/${id}/docs/gaps`),
  chatHistory: (id: number) => http.get<T.DocChatMessage[]>(`/api/repos/${id}/docs/chat`),
  chat: (id: number, question: string) => http.post<T.DocChatMessage>(`/api/repos/${id}/docs/chat`, { question }),
  selfSyncKit: (id: number) => http.get<T.KitFile[]>(`/api/repos/${id}/docs/self-sync-kit`),

  // drafts
  draft: (id: number) => http.get<T.DraftView>(`/api/drafts/${id}`),
  draftRevision: (id: number, rev: number) => http.get<T.DraftFile[]>(`/api/drafts/${id}/revisions/${rev}`),
  saveRevision: (id: number, changeType: T.RevisionChangeType, files: Record<string, string | null>, instruction?: string) =>
    http.post<{ rev: number }>(`/api/drafts/${id}/revisions`, { changeType, files, instruction }),
  propose: (id: number, instruction: string, paths: string[]) => http.post<T.ProposalResult>(`/api/drafts/${id}/propose`, { instruction, paths }),
  regenerate: (id: number, path: string, guidance: string) => http.post<T.ProposalResult>(`/api/drafts/${id}/regenerate`, { path, guidance }),
  rollback: (id: number, rev: number) => http.post<{ rev: number }>(`/api/drafts/${id}/rollback/${rev}`),
  submitDraft: (id: number) => http.post<T.DocDraft>(`/api/drafts/${id}/submit`),
  requestChanges: (id: number, note: string) => http.post<T.DocDraft>(`/api/drafts/${id}/request-changes`, { note }),
  rejectDraft: (id: number, note: string) => http.post<T.DocDraft>(`/api/drafts/${id}/reject`, { note }),
  validateDraft: (id: number) => http.get<T.ValidationResult>(`/api/drafts/${id}/validate`),
  approveDraft: (id: number) => http.post<{ commitRef: string; committed: boolean; warnings: string[] }>(`/api/drafts/${id}/approve`),
  comment: (id: number, docPath: string | null, content: string) => http.post<T.DraftComment>(`/api/drafts/${id}/comments`, { docPath, content }),
  resolveComment: (commentId: number) => http.post<void>(`/api/comments/${commentId}/resolve`),
  answerGap: (gapId: number, answer: string) => http.post<T.DocGap>(`/api/gaps/${gapId}/answer`, { answer }),
  dismissGap: (gapId: number) => http.post<void>(`/api/gaps/${gapId}/dismiss`),

  // reviews
  review: (id: number) => http.get<T.ReviewDetail>(`/api/reviews/${id}`),
  publish: (id: number, findingIds: number[], includeSummary: boolean) =>
    http.post<{ posted: number; ref: string }>(`/api/reviews/${id}/publish`, { findingIds, includeSummary }),
  feedback: (findingId: number, feedback: T.Feedback) => http.post<T.Finding>(`/api/findings/${findingId}/feedback`, { feedback }),
};
