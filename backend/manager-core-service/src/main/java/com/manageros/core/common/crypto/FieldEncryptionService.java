package com.manageros.core.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

/**
 * Authenticated field-level encryption (AES-256-GCM, 96-bit random IV, 128-bit tag) using the JDK
 * provider. Ciphertext format: {@code enc:v1:<keyId>:<base64(iv || ciphertext+tag)>}.
 */
@Service
public class FieldEncryptionService {

    private static final String PREFIX = "enc:v1:";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static volatile FieldEncryptionService instance;

    private final SecureRandom random = new SecureRandom();
    private final Map<String, SecretKey> keys = new HashMap<>();
    private final String activeKeyId;

    public FieldEncryptionService(EncryptionProperties properties) {
        if (properties == null || properties.keys() == null || properties.keys().isEmpty()) {
            throw new IllegalStateException("manageros.security.encryption.keys must be configured");
        }
        if (properties.activeKeyId() == null || !properties.keys().containsKey(properties.activeKeyId())) {
            throw new IllegalStateException("manageros.security.encryption.active-key-id must reference a configured key");
        }
        properties.keys().forEach((id, encoded) -> {
            if (id.contains(":")) {
                throw new IllegalStateException("Encryption key ids must not contain ':'");
            }
            byte[] raw;
            try {
                raw = Base64.getDecoder().decode(encoded.trim());
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("Encryption key '" + id + "' is not valid base64");
            }
            if (raw.length != 32) {
                throw new IllegalStateException("Encryption key '" + id + "' must be 32 bytes (AES-256)");
            }
            keys.put(id, new SecretKeySpec(raw, "AES"));
        });
        this.activeKeyId = properties.activeKeyId();
        instance = this;
    }

    static FieldEncryptionService instance() {
        FieldEncryptionService current = instance;
        if (current == null) {
            throw new IllegalStateException("FieldEncryptionService has not been initialised");
        }
        return current;
    }

    public String encrypt(String plaintext) {
        if (plaintext == null) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keys.get(activeKeyId), new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(activeKeyId.getBytes(StandardCharsets.UTF_8));
            byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return PREFIX + activeKeyId + ":" + Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    public String decrypt(String stored) {
        if (stored == null) {
            return null;
        }
        if (!stored.startsWith(PREFIX)) {
            throw new IllegalStateException("Value is not in the expected encrypted format");
        }
        String rest = stored.substring(PREFIX.length());
        int sep = rest.indexOf(':');
        if (sep < 0) {
            throw new IllegalStateException("Malformed encrypted value");
        }
        String keyId = rest.substring(0, sep);
        SecretKey key = keys.get(keyId);
        if (key == null) {
            throw new IllegalStateException("No decryption key configured for key id " + keyId);
        }
        try {
            byte[] data = Base64.getDecoder().decode(rest.substring(sep + 1));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, data, 0, IV_LENGTH));
            cipher.updateAAD(keyId.getBytes(StandardCharsets.UTF_8));
            byte[] pt = cipher.doFinal(data, IV_LENGTH, data.length - IV_LENGTH);
            return new String(pt, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Decryption failed", e);
        }
    }

    public boolean isActiveKey(String stored) {
        return stored != null && stored.startsWith(PREFIX + activeKeyId + ":");
    }
}
