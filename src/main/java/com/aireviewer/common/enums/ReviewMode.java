package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum ReviewMode implements CodedEnum {
    QUICK(1),
    FULL(2);

    private final short code;

    ReviewMode(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static ReviewMode fromCode(short code) {
        return CodedEnumConverter.fromCode(ReviewMode.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<ReviewMode> {
        public DbConverter() {
            super(ReviewMode.class);
        }
    }
}
