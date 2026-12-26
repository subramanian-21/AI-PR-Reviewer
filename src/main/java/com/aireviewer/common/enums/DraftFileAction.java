package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum DraftFileAction implements CodedEnum {
    CREATE(1),
    UPDATE(2),
    DELETE(3);

    private final short code;

    DraftFileAction(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static DraftFileAction fromCode(short code) {
        return CodedEnumConverter.fromCode(DraftFileAction.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<DraftFileAction> {
        public DbConverter() {
            super(DraftFileAction.class);
        }
    }
}
