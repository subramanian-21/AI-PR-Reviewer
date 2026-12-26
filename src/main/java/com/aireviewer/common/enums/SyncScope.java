package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum SyncScope implements CodedEnum {
    ALL(1),
    SELECTED(2);

    private final short code;

    SyncScope(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static SyncScope fromCode(short code) {
        return CodedEnumConverter.fromCode(SyncScope.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<SyncScope> {
        public DbConverter() {
            super(SyncScope.class);
        }
    }
}
