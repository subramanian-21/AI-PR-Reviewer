package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum ChatRole implements CodedEnum {
    USER(1),
    ASSISTANT(2);

    private final short code;

    ChatRole(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static ChatRole fromCode(short code) {
        return CodedEnumConverter.fromCode(ChatRole.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<ChatRole> {
        public DbConverter() {
            super(ChatRole.class);
        }
    }
}
