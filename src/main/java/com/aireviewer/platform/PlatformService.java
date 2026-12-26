package com.aireviewer.platform;

import com.aireviewer.common.audit.AuditService;
import com.aireviewer.common.crypto.CryptoService;
import com.aireviewer.common.enums.AuditAction;
import com.aireviewer.common.enums.PlatformType;
import com.aireviewer.common.enums.TargetType;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.common.util.Json;
import com.aireviewer.domain.Platform;
import com.aireviewer.domain.repository.PlatformRepository;
import com.aireviewer.security.AccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PlatformService {

    private final PlatformRepository platformRepository;
    private final CryptoService cryptoService;
    private final AuditService auditService;
    private final AccessGuard accessGuard;

    public record PlatformRequest(PlatformType type, String name, String webUrl, String apiUrl, String oauthClientId,
                                  String oauthClientSecret, String oauthScopes, Boolean loginEnabled, Boolean enabled) {
    }

    /** Login buttons: id + name only. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> loginOptions() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Platform p : platformRepository.findByEnabledTrueAndLoginEnabledTrueOrderByIdAsc()) {
            out.add(Json.map("id", p.getId(), "name", p.getName(), "type", p.getType().name()));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<Platform> list(Long userId) {
        accessGuard.requireSystemAdmin(userId);
        return platformRepository.findAllByOrderByIdAsc();
    }

    @Transactional
    public Platform create(Long userId, PlatformRequest req) {
        if (userId != null) {
            accessGuard.requireSystemAdmin(userId);
        }
        if (req.type() != PlatformType.GITHUB) {
            throw ApiException.badRequest("Only GITHUB platforms are supported right now");
        }
        if (blank(req.name()) || blank(req.webUrl()) || blank(req.apiUrl()) || blank(req.oauthClientId()) || blank(req.oauthClientSecret())) {
            throw ApiException.badRequest("name, webUrl, apiUrl, oauthClientId and oauthClientSecret are required");
        }
        Platform p = new Platform();
        p.setType(req.type());
        p.setCreatedBy(userId);
        apply(p, req);
        p = platformRepository.save(p);
        auditService.record(null, userId, AuditAction.PLATFORM_ADDED, TargetType.PLATFORM, p.getId(),
                Json.map("name", p.getName(), "apiUrl", p.getApiUrl()));
        return p;
    }

    @Transactional
    public Platform update(Long userId, Long platformId, PlatformRequest req) {
        accessGuard.requireSystemAdmin(userId);
        Platform p = platformRepository.findById(platformId).orElseThrow(() -> ApiException.notFound("Platform"));
        boolean wasEnabled = p.isEnabled();
        apply(p, req);
        AuditAction action = AuditAction.PLATFORM_UPDATED;
        if (wasEnabled && !p.isEnabled()) {
            action = AuditAction.PLATFORM_DISABLED;
        } else if (!wasEnabled && p.isEnabled()) {
            action = AuditAction.PLATFORM_ENABLED;
        }
        auditService.record(null, userId, action, TargetType.PLATFORM, p.getId(), Json.map("name", p.getName()));
        return p;
    }

    private void apply(Platform p, PlatformRequest req) {
        if (!blank(req.name())) {
            p.setName(req.name().trim());
        }
        if (!blank(req.webUrl())) {
            p.setWebUrl(req.webUrl().trim());
        }
        if (!blank(req.apiUrl())) {
            p.setApiUrl(req.apiUrl().trim());
        }
        if (!blank(req.oauthClientId())) {
            p.setOauthClientId(req.oauthClientId().trim());
        }
        if (!blank(req.oauthClientSecret())) {
            p.setOauthClientSecretEnc(cryptoService.encrypt(req.oauthClientSecret().trim()));
        }
        if (!blank(req.oauthScopes())) {
            p.setOauthScopes(req.oauthScopes().trim());
        }
        if (req.loginEnabled() != null) {
            p.setLoginEnabled(req.loginEnabled());
        }
        if (req.enabled() != null) {
            p.setEnabled(req.enabled());
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
