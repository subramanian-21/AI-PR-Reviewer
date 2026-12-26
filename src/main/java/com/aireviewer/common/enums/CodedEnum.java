package com.aireviewer.common.enums;

/** An enum stored in the database as a permanent SMALLINT code (never the ordinal). */
public interface CodedEnum {
    short getCode();
}
