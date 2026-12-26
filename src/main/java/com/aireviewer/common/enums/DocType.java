package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum DocType implements CodedEnum {
    OVERVIEW(1),
    CODE_STRUCTURE(2),
    DESIGN(3),
    FUNCTIONAL_SPEC(4);

    private final short code;

    DocType(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static DocType fromCode(short code) {
        return CodedEnumConverter.fromCode(DocType.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<DocType> {
        public DbConverter() {
            super(DocType.class);
        }
    }
}
