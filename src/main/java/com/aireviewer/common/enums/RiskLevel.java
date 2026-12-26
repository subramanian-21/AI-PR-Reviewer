package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum RiskLevel implements CodedEnum {
    LOW(1),
    MEDIUM(2),
    HIGH(3);

    private final short code;

    RiskLevel(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static RiskLevel fromCode(short code) {
        return CodedEnumConverter.fromCode(RiskLevel.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<RiskLevel> {
        public DbConverter() {
            super(RiskLevel.class);
        }
    }
}
