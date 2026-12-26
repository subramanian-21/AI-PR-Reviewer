package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum WorkspaceRole implements CodedEnum {
    ADMIN(1),
    MEMBER(2);

    private final short code;

    WorkspaceRole(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static WorkspaceRole fromCode(short code) {
        return CodedEnumConverter.fromCode(WorkspaceRole.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<WorkspaceRole> {
        public DbConverter() {
            super(WorkspaceRole.class);
        }
    }
}
