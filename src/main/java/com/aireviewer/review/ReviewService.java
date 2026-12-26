package com.aireviewer.review;

import com.aireviewer.common.audit.AuditService;
import com.aireviewer.common.enums.*;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.common.jobs.JobService;
import com.aireviewer.common.util.Json;
import com.aireviewer.doc.DocIndexer;
import com.aireviewer.domain.CodeRepo;
import com.aireviewer.domain.Finding;
import com.aireviewer.domain.Job;
import com.aireviewer.domain.Review;
import com.aireviewer.domain.repository.FindingRepository;
import com.aireviewer.domain.repository.ReviewRepository;
import com.aireviewer.scm.ScmClient;
import com.aireviewer.scm.ScmClientFactory;
import com.aireviewer.scm.ScmModels.ScmReviewComment;
import com.aireviewer.security.AccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class ReviewService {

    private final AccessGuard accessGuard;
    private final ReviewRepository reviewRepository;
    private final FindingRepository findingRepository;
    private final DocIndexer docIndexer;
    private final JobService jobService;
    private final ReviewEngine reviewEngine;
    private final ScmClientFactory scmClientFactory;
    private final AuditService auditService;

    @Transactional
    public Map<String, Object> request(Long repoId, int prNumber, ReviewMode mode, boolean syncFirst, Long userId) {
        CodeRepo repo = accessGuard.requireRepoMember(userId, repoId);
        ReviewMode m = mode == null ? ReviewMode.QUICK : mode;
        if (m == ReviewMode.FULL && !docIndexer.hasBaseDocs(repoId)) {
            throw ApiException.badRequest("Full review needs the base design docs (ARCHITECTURE.md and CODE_STRUCTURE.md). "
                    + "Generate them first, or run a Quick review.");
        }
        Review review = new Review();
        review.setRepoId(repoId);
        review.setRequestedBy(userId);
        review.setPrNumber(prNumber);
        review.setMode(m);
        review = reviewRepository.save(review);
        Long reviewId = review.getId();
        boolean outdated = repo.getDocStatus() == DocStatus.DOC_OUTDATED;
        Job job = jobService.submit(JobType.REVIEW, TargetType.REVIEW, reviewId, userId, ctx -> reviewEngine.run(reviewId, syncFirst, ctx));
        return Json.map("review", review, "job", job, "docsOutdated", outdated && !syncFirst);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> get(Long reviewId, Long userId) {
        Review review = load(reviewId);
        CodeRepo repo = accessGuard.requireRepoMember(userId, review.getRepoId());
        return Json.map("review", review, "repo", Json.map("id", repo.getId(), "fullName", repo.getFullName()),
                "findings", findingRepository.findByReviewIdOrderBySeverityDescIdAsc(reviewId));
    }

    @Transactional(readOnly = true)
    public List<Review> forPull(Long repoId, int prNumber, Long userId) {
        accessGuard.requireRepoMember(userId, repoId);
        return reviewRepository.findByRepoIdAndPrNumberOrderByCreatedAtDesc(repoId, prNumber);
    }

    @Transactional
    public Finding feedback(Long findingId, Feedback feedback, Long userId) {
        Finding f = findingRepository.findById(findingId).orElseThrow(() -> ApiException.notFound("Finding"));
        accessGuard.requireRepoMember(userId, load(f.getReviewId()).getRepoId());
        f.setFeedback(feedback);
        f.setFeedbackBy(userId);
        return f;
    }

    /** Posts the selected findings as inline comments + one summary, under the user's own account. */
    @Transactional
    public Map<String, Object> publish(Long reviewId, List<Long> findingIds, boolean includeSummary, Long userId) {
        Review review = load(reviewId);
        CodeRepo repo = accessGuard.requireRepoMember(userId, review.getRepoId());
        if (review.getStatus() != ReviewStatus.DONE) {
            throw ApiException.badRequest("The review has not finished");
        }
        Set<Long> wanted = new HashSet<>(findingIds == null ? List.of() : findingIds);
        List<Finding> selected = findingRepository.findByReviewIdOrderBySeverityDescIdAsc(reviewId).stream()
                .filter(f -> wanted.contains(f.getId()) && !f.isPosted()).toList();
        if (selected.isEmpty() && !includeSummary) {
            throw ApiException.badRequest("Select at least one finding");
        }
        List<ScmReviewComment> inline = new ArrayList<>();
        StringBuilder outside = new StringBuilder();
        for (Finding f : selected) {
            String body = commentBody(f);
            if (f.isInDiff()) {
                inline.add(new ScmReviewComment(f.getFilePath(), f.getStartLine(), body));
            } else {
                outside.append("\n**").append(f.getFilePath()).append(':').append(f.getStartLine()).append("**: ").append(body).append('\n');
            }
        }
        String summary = (includeSummary ? review.getSummary() : "AI review findings") + (outside.length() > 0 ? "\n### Outside the diff\n" + outside : "");
        ScmClient client = scmClientFactory.forUser(userId, repo.getPlatformId());
        String ref;
        try {
            ref = client.postReview(repo.getFullName(), review.getPrNumber(), review.getHeadSha(), summary, inline);
        } catch (RuntimeException e) {
            // e.g. a line moved after a new push: fall back to one plain comment
            StringBuilder all = new StringBuilder(summary);
            inline.forEach(c -> all.append("\n**").append(c.path()).append(':').append(c.line()).append("**: ").append(c.body()).append('\n'));
            ref = client.postIssueComment(repo.getFullName(), review.getPrNumber(), all.toString());
        }
        for (Finding f : selected) {
            f.setPosted(true);
            f.setPostedCommentId(ref);
        }
        auditService.record(accessGuard.teamIdOfRepo(repo), userId, AuditAction.FINDINGS_POSTED, TargetType.REVIEW, reviewId,
                Json.map("pr", review.getPrNumber(), "count", selected.size(), "ref", ref));
        return Json.map("posted", selected.size(), "ref", ref);
    }

    private static String commentBody(Finding f) {
        StringBuilder sb = new StringBuilder("**[").append(f.getSeverity()).append(" · ").append(f.getCategory()).append("]** ").append(f.getMessage());
        if (f.getSuggestion() != null && !f.getSuggestion().isBlank()) {
            sb.append("\n\nSuggestion: ").append(f.getSuggestion());
        }
        return sb.toString();
    }

    private Review load(Long id) {
        return reviewRepository.findById(id).orElseThrow(() -> ApiException.notFound("Review"));
    }
}
