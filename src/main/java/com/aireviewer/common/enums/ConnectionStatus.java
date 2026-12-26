package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum ConnectionStatus implements CodedEnum {
    ACTIVE(1),
    REVOKED(2);

    private final short code;

    ConnectionStatus(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static ConnectionStatus fromCode(short code) {
        return CodedEnumConverter.fromCode(ConnectionStatus.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<ConnectionStatus> {
        public DbConverter() {
            super(ConnectionStatus.class);
        }
    }
}
