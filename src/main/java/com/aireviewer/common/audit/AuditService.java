package com.aireviewer.common.audit;

import com.aireviewer.common.enums.AuditAction;
import com.aireviewer.common.enums.TargetType;
import com.aireviewer.domain.AuditLog;
import com.aireviewer.domain.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/** Append-only audit trail. Joins the caller's transaction, so a rolled back action leaves no audit row. */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    @Transactional
    public void record(Long teamId, Long userId, AuditAction action, TargetType targetType, Long targetId, Map<String, Object> details) {
        AuditLog log = new AuditLog();
        log.setTeamId(teamId);
        log.setUserId(userId);
        log.setAction(action);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setDetails(details);
        auditLogRepository.save(log);
    }
}
