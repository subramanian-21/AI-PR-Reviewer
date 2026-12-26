package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum ReviewStatus implements CodedEnum {
    QUEUED(1),
    RUNNING(2),
    DONE(3),
    FAILED(4);

    private final short code;

    ReviewStatus(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static ReviewStatus fromCode(short code) {
        return CodedEnumConverter.fromCode(ReviewStatus.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<ReviewStatus> {
        public DbConverter() {
            super(ReviewStatus.class);
        }
    }
}
