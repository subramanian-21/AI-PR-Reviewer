package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum Severity implements CodedEnum {
    LOW(1),
    MEDIUM(2),
    HIGH(3),
    CRITICAL(4);

    private final short code;

    Severity(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static Severity fromCode(short code) {
        return CodedEnumConverter.fromCode(Severity.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<Severity> {
        public DbConverter() {
            super(Severity.class);
        }
    }
}
