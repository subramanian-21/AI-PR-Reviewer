package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum NotificationType implements CodedEnum {
    DRAFT_SUBMITTED(1),
    CHANGES_REQUESTED(2),
    DRAFT_REJECTED(3),
    DRAFT_COMMITTED(4),
    TEAM_INVITE(5),
    SYNC_DONE(6),
    REVIEW_DONE(7),
    DRAFT_READY(8);

    private final short code;

    NotificationType(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static NotificationType fromCode(short code) {
        return CodedEnumConverter.fromCode(NotificationType.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<NotificationType> {
        public DbConverter() {
            super(NotificationType.class);
        }
    }
}
