package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum SyncStatus implements CodedEnum {
    RUNNING(1),
    AWAITING_REVIEW(2),
    DONE(3),
    FAILED(4);

    private final short code;

    SyncStatus(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static SyncStatus fromCode(short code) {
        return CodedEnumConverter.fromCode(SyncStatus.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<SyncStatus> {
        public DbConverter() {
            super(SyncStatus.class);
        }
    }
}
