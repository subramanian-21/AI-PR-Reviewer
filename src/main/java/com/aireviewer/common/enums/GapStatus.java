package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum GapStatus implements CodedEnum {
    OPEN(1),
    ANSWERED(2),
    DISMISSED(3);

    private final short code;

    GapStatus(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static GapStatus fromCode(short code) {
        return CodedEnumConverter.fromCode(GapStatus.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<GapStatus> {
        public DbConverter() {
            super(GapStatus.class);
        }
    }
}
