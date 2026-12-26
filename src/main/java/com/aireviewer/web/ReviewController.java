package com.aireviewer.web;

import com.aireviewer.common.enums.Feedback;
import com.aireviewer.domain.Finding;
import com.aireviewer.review.ReviewService;
import com.aireviewer.security.AppPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;

    public record PublishRequest(List<Long> findingIds, Boolean includeSummary) {
    }

    public record FeedbackRequest(Feedback feedback) {
    }

    @GetMapping("/reviews/{id}")
    public Map<String, Object> get(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id) {
        return reviewService.get(id, me.getUserId());
    }

    @PostMapping("/reviews/{id}/publish")
    public Map<String, Object> publish(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id, @RequestBody PublishRequest req) {
        return reviewService.publish(id, req.findingIds(), !Boolean.FALSE.equals(req.includeSummary()), me.getUserId());
    }

    @PostMapping("/findings/{id}/feedback")
    public Finding feedback(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id, @RequestBody FeedbackRequest req) {
        return reviewService.feedback(id, req.feedback(), me.getUserId());
    }
}
