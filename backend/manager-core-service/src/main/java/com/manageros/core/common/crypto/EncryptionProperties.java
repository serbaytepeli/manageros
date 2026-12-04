package com.manageros.core.common.crypto;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Data encryption keys. Keys are base64-encoded 256-bit AES keys supplied through the environment
 * (never stored in the database or source code). Multiple keys enable rotation: new data is written
 * with {@code activeKeyId}; older ciphertext remains readable while its key is configured.
 */
@ConfigurationProperties(prefix = "manageros.security.encryption")
public record EncryptionProperties(String activeKeyId, Map<String, String> keys) {
}
