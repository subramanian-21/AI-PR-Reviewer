package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum DraftStatus implements CodedEnum {
    OPEN(1),
    IN_REVIEW(2),
    CHANGES_REQUESTED(3),
    REJECTED(4),
    APPROVED(5),
    COMMITTED(6);

    private final short code;

    DraftStatus(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static DraftStatus fromCode(short code) {
        return CodedEnumConverter.fromCode(DraftStatus.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<DraftStatus> {
        public DbConverter() {
            super(DraftStatus.class);
        }
    }
}
