package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum Feedback implements CodedEnum {
    UP(1),
    DOWN(2);

    private final short code;

    Feedback(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static Feedback fromCode(short code) {
        return CodedEnumConverter.fromCode(Feedback.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<Feedback> {
        public DbConverter() {
            super(Feedback.class);
        }
    }
}
