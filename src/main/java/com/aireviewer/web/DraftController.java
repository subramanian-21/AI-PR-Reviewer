package com.aireviewer.web;

import com.aireviewer.common.enums.RevisionChangeType;
import com.aireviewer.doc.DocValidator;
import com.aireviewer.doc.DraftService;
import com.aireviewer.domain.DocDraft;
import com.aireviewer.domain.DocDraftComment;
import com.aireviewer.domain.DocGap;
import com.aireviewer.security.AppPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class DraftController {

    private final DraftService draftService;

    /** files: relative doc path -> full content; null content deletes the file. */
    public record SaveRequest(RevisionChangeType changeType, String instruction, Map<String, String> files) {
    }

    public record InstructionRequest(String instruction, List<String> paths) {
    }

    public record RegenerateRequest(String path, String guidance) {
    }

    public record NoteRequest(String note) {
    }

    public record CommentRequest(String docPath, String anchor, String content) {
    }

    public record AnswerRequest(String answer) {
    }

    @GetMapping("/drafts/{id}")
    public Map<String, Object> get(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id) {
        return draftService.view(id, me.getUserId());
    }

    @GetMapping("/drafts/{id}/revisions/{rev}")
    public List<Map<String, Object>> revision(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id, @PathVariable int rev) {
        return draftService.revisionFiles(id, rev, me.getUserId());
    }

    @PostMapping("/drafts/{id}/revisions")
    public Map<String, Object> save(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id, @RequestBody SaveRequest req) {
        RevisionChangeType type = req.changeType() == null ? RevisionChangeType.USER_EDIT : req.changeType();
        return Map.of("rev", draftService.saveRevision(id, me.getUserId(), type, req.instruction(), req.files()));
    }

    @PostMapping("/drafts/{id}/propose")
    public DraftService.ProposalResult propose(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id, @RequestBody InstructionRequest req) {
        return draftService.proposeInstruction(id, me.getUserId(), req.instruction(), req.paths());
    }

    @PostMapping("/drafts/{id}/regenerate")
    public DraftService.ProposalResult regenerate(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id, @RequestBody RegenerateRequest req) {
        return draftService.proposeRegenerate(id, me.getUserId(), req.path(), req.guidance());
    }

    @PostMapping("/drafts/{id}/rollback/{rev}")
    public Map<String, Object> rollback(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id, @PathVariable int rev) {
        return Map.of("rev", draftService.rollback(id, me.getUserId(), rev));
    }

    @PostMapping("/drafts/{id}/submit")
    public DocDraft submit(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id) {
        return draftService.submit(id, me.getUserId());
    }

    @PostMapping("/drafts/{id}/request-changes")
    public DocDraft requestChanges(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id, @RequestBody NoteRequest req) {
        return draftService.requestChanges(id, me.getUserId(), req.note());
    }

    @PostMapping("/drafts/{id}/reject")
    public DocDraft reject(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id, @RequestBody NoteRequest req) {
        return draftService.reject(id, me.getUserId(), req.note());
    }

    @GetMapping("/drafts/{id}/validate")
    public DocValidator.ValidationResult validate(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id) {
        return draftService.validate(id, me.getUserId());
    }

    @PostMapping("/drafts/{id}/approve")
    public Map<String, Object> approve(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id) {
        return draftService.approve(id, me.getUserId());
    }

    @PostMapping("/drafts/{id}/comments")
    public DocDraftComment comment(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id, @RequestBody CommentRequest req) {
        return draftService.addComment(id, me.getUserId(), req.docPath(), req.anchor(), req.content());
    }

    @PostMapping("/comments/{commentId}/resolve")
    public void resolve(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long commentId) {
        draftService.resolveComment(commentId, me.getUserId());
    }

    @PostMapping("/gaps/{gapId}/answer")
    public DocGap answer(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long gapId, @RequestBody AnswerRequest req) {
        return draftService.answerGap(gapId, me.getUserId(), req.answer());
    }

    @PostMapping("/gaps/{gapId}/dismiss")
    public void dismiss(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long gapId) {
        draftService.dismissGap(gapId, me.getUserId());
    }
}
