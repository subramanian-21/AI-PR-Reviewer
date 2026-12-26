package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum RevisionChangeType implements CodedEnum {
    AI_GENERATED(1),
    USER_EDIT(2),
    AI_INSTRUCTION(3),
    GAP_ANSWER(4),
    REGENERATE(5),
    SYNC_UPDATE(6),
    ROLLBACK(7);

    private final short code;

    RevisionChangeType(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static RevisionChangeType fromCode(short code) {
        return CodedEnumConverter.fromCode(RevisionChangeType.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<RevisionChangeType> {
        public DbConverter() {
            super(RevisionChangeType.class);
        }
    }
}
