package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum TargetType implements CodedEnum {
    PLATFORM(1),
    TEAM(2),
    WORKSPACE(3),
    REPO(4),
    DOC(5),
    SYNC_RUN(6),
    REVIEW(7),
    MEMBER(8),
    DRAFT(9);

    private final short code;

    TargetType(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static TargetType fromCode(short code) {
        return CodedEnumConverter.fromCode(TargetType.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<TargetType> {
        public DbConverter() {
            super(TargetType.class);
        }
    }
}
