package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum DraftSource implements CodedEnum {
    GENERATE(1),
    SYNC(2),
    MANUAL_EDIT(3);

    private final short code;

    DraftSource(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static DraftSource fromCode(short code) {
        return CodedEnumConverter.fromCode(DraftSource.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<DraftSource> {
        public DbConverter() {
            super(DraftSource.class);
        }
    }
}
