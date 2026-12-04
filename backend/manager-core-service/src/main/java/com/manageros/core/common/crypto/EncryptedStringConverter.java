package com.manageros.core.common.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** JPA converter that transparently encrypts sensitive text columns (suffix {@code _enc}). */
@Converter
public class EncryptedStringConverter implements AttributeConverter<String, String> {

    @Override
    public String convertToDatabaseColumn(String attribute) {
        return attribute == null ? null : FieldEncryptionService.instance().encrypt(attribute);
    }

    @Override
    public String convertToEntityAttribute(String dbData) {
        return dbData == null ? null : FieldEncryptionService.instance().decrypt(dbData);
    }
}
