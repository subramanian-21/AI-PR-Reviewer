package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum PlatformType implements CodedEnum {
    GITHUB(1),
    GITLAB(2);

    private final short code;

    PlatformType(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static PlatformType fromCode(short code) {
        return CodedEnumConverter.fromCode(PlatformType.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<PlatformType> {
        public DbConverter() {
            super(PlatformType.class);
        }
    }
}
