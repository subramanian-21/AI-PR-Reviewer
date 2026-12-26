package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum GapType implements CodedEnum {
    DOUBT(1),
    MISSING_REPO(2),
    UNCLEAR(3);

    private final short code;

    GapType(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static GapType fromCode(short code) {
        return CodedEnumConverter.fromCode(GapType.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<GapType> {
        public DbConverter() {
            super(GapType.class);
        }
    }
}
