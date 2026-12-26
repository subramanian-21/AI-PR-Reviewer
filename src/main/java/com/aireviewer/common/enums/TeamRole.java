package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum TeamRole implements CodedEnum {
    ADMIN(1),
    MEMBER(2);

    private final short code;

    TeamRole(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static TeamRole fromCode(short code) {
        return CodedEnumConverter.fromCode(TeamRole.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<TeamRole> {
        public DbConverter() {
            super(TeamRole.class);
        }
    }
}
