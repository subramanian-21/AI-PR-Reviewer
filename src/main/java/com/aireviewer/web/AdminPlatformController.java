package com.aireviewer.web;

import com.aireviewer.domain.Platform;
import com.aireviewer.platform.PlatformService;
import com.aireviewer.platform.PlatformService.PlatformRequest;
import com.aireviewer.security.AppPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** System admin console: configure SCM platforms (OAuth apps). */
@RestController
@RequestMapping("/api/admin/platforms")
@RequiredArgsConstructor
public class AdminPlatformController {

    private final PlatformService platformService;

    @GetMapping
    public List<Platform> list(@AuthenticationPrincipal AppPrincipal me) {
        return platformService.list(me.getUserId());
    }

    @PostMapping
    public Platform create(@AuthenticationPrincipal AppPrincipal me, @RequestBody PlatformRequest req) {
        return platformService.create(me.getUserId(), req);
    }

    @PutMapping("/{id}")
    public Platform update(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id, @RequestBody PlatformRequest req) {
        return platformService.update(me.getUserId(), id, req);
    }
}
