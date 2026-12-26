package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum JobType implements CodedEnum {
    DOC_GENERATE(1),
    SYNC(2),
    REVIEW(3),
    DOC_COMMIT(4);

    private final short code;

    JobType(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static JobType fromCode(short code) {
        return CodedEnumConverter.fromCode(JobType.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<JobType> {
        public DbConverter() {
            super(JobType.class);
        }
    }
}
