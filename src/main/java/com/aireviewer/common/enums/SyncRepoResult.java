package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum SyncRepoResult implements CodedEnum {
    PENDING(1),
    UP_TO_DATE(2),
    SHA_BUMPED(3),
    DRAFTED(4),
    APPROVED(5),
    FAILED(6),
    SKIPPED(7);

    private final short code;

    SyncRepoResult(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static SyncRepoResult fromCode(short code) {
        return CodedEnumConverter.fromCode(SyncRepoResult.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<SyncRepoResult> {
        public DbConverter() {
            super(SyncRepoResult.class);
        }
    }
}
