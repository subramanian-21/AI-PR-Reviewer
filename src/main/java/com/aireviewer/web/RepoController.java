package com.aireviewer.web;

import com.aireviewer.common.enums.ReviewMode;
import com.aireviewer.domain.*;
import com.aireviewer.doc.DocService;
import com.aireviewer.doc.DraftService;
import com.aireviewer.review.ReviewService;
import com.aireviewer.security.AppPrincipal;
import com.aireviewer.workspace.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/repos/{repoId}")
@RequiredArgsConstructor
public class RepoController {

    private final WorkspaceService workspaceService;
    private final DocService docService;
    private final DraftService draftService;
    private final ReviewService reviewService;

    public record ChatRequest(String question) {
    }

    public record ReviewRequest(ReviewMode mode, Boolean syncFirst) {
    }

    @GetMapping
    public Map<String, Object> get(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId) {
        return workspaceService.repoDetail(repoId, me.getUserId());
    }

    @DeleteMapping
    public void remove(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId) {
        workspaceService.removeRepo(repoId, me.getUserId());
    }

    @PutMapping("/settings")
    public CodeRepo settings(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId, @RequestBody WorkspaceService.RepoSettings req) {
        return workspaceService.updateSettings(repoId, me.getUserId(), req);
    }

    @PostMapping("/reconnect")
    public CodeRepo reconnect(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId) {
        return workspaceService.reconnect(repoId, me.getUserId());
    }

    @GetMapping("/pulls")
    public List<Map<String, Object>> pulls(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId) {
        return workspaceService.pulls(repoId, me.getUserId());
    }

    @GetMapping("/pulls/{number}/reviews")
    public List<Review> reviews(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId, @PathVariable int number) {
        return reviewService.forPull(repoId, number, me.getUserId());
    }

    @PostMapping("/pulls/{number}/reviews")
    public Map<String, Object> review(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId, @PathVariable int number,
                                      @RequestBody ReviewRequest req) {
        return reviewService.request(repoId, number, req.mode(), Boolean.TRUE.equals(req.syncFirst()), me.getUserId());
    }

    @GetMapping("/docs")
    public List<DesignDoc> docs(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId) {
        return docService.list(repoId, me.getUserId());
    }

    @GetMapping("/docs/content")
    public Map<String, Object> content(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId, @RequestParam String path) {
        return docService.content(repoId, me.getUserId(), path);
    }

    @PostMapping("/docs/refresh")
    public List<DesignDoc> refresh(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId) {
        return docService.refresh(repoId, me.getUserId());
    }

    @PostMapping("/docs/generate")
    public Job generate(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId) {
        return docService.generate(repoId, me.getUserId());
    }

    @PostMapping("/docs/drafts")
    public DocDraft startDraft(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId) {
        return draftService.startManualDraft(repoId, me.getUserId());
    }

    @GetMapping("/docs/gaps")
    public List<DocGap> gaps(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId) {
        return docService.gaps(repoId, me.getUserId());
    }

    @GetMapping("/docs/chat")
    public List<DocChatMessage> chatHistory(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId) {
        return docService.chatHistory(repoId, me.getUserId());
    }

    @PostMapping("/docs/chat")
    public DocChatMessage chat(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId, @RequestBody ChatRequest req) {
        return docService.chat(repoId, me.getUserId(), req.question());
    }

    @GetMapping("/docs/self-sync-kit")
    public List<Map<String, Object>> kit(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long repoId) {
        return docService.selfSyncKit(repoId, me.getUserId());
    }
}
