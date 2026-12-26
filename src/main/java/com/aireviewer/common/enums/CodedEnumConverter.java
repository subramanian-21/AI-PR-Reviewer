package com.aireviewer.common.enums;

import jakarta.persistence.AttributeConverter;

public abstract class CodedEnumConverter<E extends Enum<E> & CodedEnum> implements AttributeConverter<E, Short> {

    private final Class<E> type;

    protected CodedEnumConverter(Class<E> type) {
        this.type = type;
    }

    @Override
    public Short convertToDatabaseColumn(E value) {
        return value == null ? null : value.getCode();
    }

    @Override
    public E convertToEntityAttribute(Short code) {
        return code == null ? null : fromCode(type, code);
    }

    public static <T extends Enum<T> & CodedEnum> T fromCode(Class<T> type, short code) {
        for (T value : type.getEnumConstants()) {
            if (value.getCode() == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown " + type.getSimpleName() + " code: " + code);
    }
}
