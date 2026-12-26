package com.aireviewer.web;

import com.aireviewer.common.jobs.JobService;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.common.notify.NotificationService;
import com.aireviewer.domain.Job;
import com.aireviewer.domain.Notification;
import com.aireviewer.security.AppPrincipal;
import com.aireviewer.team.TeamService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class MeController {

    private final TeamService teamService;
    private final NotificationService notificationService;
    private final JobService jobService;

    @GetMapping("/me")
    public Map<String, Object> me(@AuthenticationPrincipal AppPrincipal me) {
        Map<String, Object> out = teamService.me(me.getUserId());
        out.put("login", me.getLogin());
        out.put("systemAdmin", me.isSystemAdmin());
        return out;
    }

    @GetMapping("/notifications")
    public List<Notification> notifications(@AuthenticationPrincipal AppPrincipal me) {
        return notificationService.list(me.getUserId());
    }

    @PostMapping("/notifications/{id}/read")
    public void read(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id) {
        notificationService.markRead(me.getUserId(), id);
    }

    @PostMapping("/notifications/read-all")
    public void readAll(@AuthenticationPrincipal AppPrincipal me) {
        notificationService.markAllRead(me.getUserId());
    }

    @GetMapping("/jobs/{id}")
    public Job job(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id) {
        Job job = jobService.get(id);
        if (job == null || (!me.getUserId().equals(job.getCreatedBy()) && !me.isSystemAdmin())) {
            throw ApiException.notFound("Job");
        }
        return job;
    }
}
