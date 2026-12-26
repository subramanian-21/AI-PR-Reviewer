package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum DocStatus implements CodedEnum {
    NO_DOC(1),
    GENERATING_DOC(2),
    AWAITING_DOC_REVIEW(3),
    READY(4),
    DOC_OUTDATED(5);

    private final short code;

    DocStatus(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static DocStatus fromCode(short code) {
        return CodedEnumConverter.fromCode(DocStatus.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<DocStatus> {
        public DbConverter() {
            super(DocStatus.class);
        }
    }
}
