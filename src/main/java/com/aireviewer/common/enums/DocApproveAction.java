package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum DocApproveAction implements CodedEnum {
    PR(1),
    COMMIT(2);

    private final short code;

    DocApproveAction(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static DocApproveAction fromCode(short code) {
        return CodedEnumConverter.fromCode(DocApproveAction.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<DocApproveAction> {
        public DbConverter() {
            super(DocApproveAction.class);
        }
    }
}
