package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum UserStatus implements CodedEnum {
    ACTIVE(1),
    DISABLED(2);

    private final short code;

    UserStatus(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static UserStatus fromCode(short code) {
        return CodedEnumConverter.fromCode(UserStatus.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<UserStatus> {
        public DbConverter() {
            super(UserStatus.class);
        }
    }
}
