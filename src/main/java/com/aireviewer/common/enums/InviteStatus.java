package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum InviteStatus implements CodedEnum {
    PENDING(1),
    ACCEPTED(2),
    EXPIRED(3),
    REVOKED(4);

    private final short code;

    InviteStatus(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static InviteStatus fromCode(short code) {
        return CodedEnumConverter.fromCode(InviteStatus.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<InviteStatus> {
        public DbConverter() {
            super(InviteStatus.class);
        }
    }
}
