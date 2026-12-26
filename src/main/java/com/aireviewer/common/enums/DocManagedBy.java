package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum DocManagedBy implements CodedEnum {
    BOT(1),
    SELF(2);

    private final short code;

    DocManagedBy(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static DocManagedBy fromCode(short code) {
        return CodedEnumConverter.fromCode(DocManagedBy.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<DocManagedBy> {
        public DbConverter() {
            super(DocManagedBy.class);
        }
    }
}
