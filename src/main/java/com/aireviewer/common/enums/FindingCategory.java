package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum FindingCategory implements CodedEnum {
    BUG(1),
    SECURITY(2),
    ARCHITECTURE(3),
    CROSS_REPO(4),
    PERFORMANCE(5),
    STYLE(6),
    SPEC(7);

    private final short code;

    FindingCategory(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static FindingCategory fromCode(short code) {
        return CodedEnumConverter.fromCode(FindingCategory.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<FindingCategory> {
        public DbConverter() {
            super(FindingCategory.class);
        }
    }
}
