package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum AuditAction implements CodedEnum {
    PLATFORM_ADDED(1),
    PLATFORM_UPDATED(2),
    PLATFORM_DISABLED(3),
    PLATFORM_ENABLED(4),
    TEAM_CREATED(10),
    TEAM_RENAMED(11),
    MEMBER_INVITED(12),
    INVITE_REVOKED(13),
    MEMBER_JOINED(14),
    MEMBER_ROLE_CHANGED(15),
    MEMBER_REMOVED(16),
    WORKSPACE_CREATED(20),
    WORKSPACE_UPDATED(21),
    WORKSPACE_DELETED(22),
    WS_MEMBER_ADDED(23),
    WS_MEMBER_ROLE_CHANGED(24),
    WS_MEMBER_REMOVED(25),
    REPO_ADDED(30),
    REPO_REMOVED(31),
    REPO_RECONNECTED(32),
    DOC_SETTINGS_CHANGED(33),
    DOC_GENERATED(40),
    DOC_DRAFT_EDITED(41),
    DOC_AI_INSTRUCTION(42),
    DOC_REGENERATED(43),
    DOC_DRAFT_SUBMITTED(44),
    DOC_CHANGES_REQUESTED(45),
    DOC_APPROVED(46),
    DOC_REJECTED(47),
    DOC_COMMITTED(48),
    SYNC_STARTED(50),
    SYNC_COMPLETED(51),
    REVIEW_RUN(60),
    REVIEW_SKIPPED_SYNC(61),
    FINDINGS_POSTED(62);

    private final short code;

    AuditAction(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static AuditAction fromCode(short code) {
        return CodedEnumConverter.fromCode(AuditAction.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<AuditAction> {
        public DbConverter() {
            super(AuditAction.class);
        }
    }
}
