package com.aireviewer.common.enums;

import jakarta.persistence.Converter;

public enum JobStatus implements CodedEnum {
    QUEUED(1),
    RUNNING(2),
    DONE(3),
    FAILED(4);

    private final short code;

    JobStatus(int code) {
        this.code = (short) code;
    }

    @Override
    public short getCode() {
        return code;
    }

    public static JobStatus fromCode(short code) {
        return CodedEnumConverter.fromCode(JobStatus.class, code);
    }

    @Converter(autoApply = true)
    public static class DbConverter extends CodedEnumConverter<JobStatus> {
        public DbConverter() {
            super(JobStatus.class);
        }
    }
}
