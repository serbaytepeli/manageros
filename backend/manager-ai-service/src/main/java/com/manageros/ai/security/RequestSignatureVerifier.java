package com.manageros.ai.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Verifies HMAC-SHA256 signatures produced by the core service. The canonical string is
 * {@code epochSeconds \n METHOD \n path \n sha256hex(body)}.
 */
public final class RequestSignatureVerifier {

    public static final String TIMESTAMP_HEADER = "X-ManagerOS-Timestamp";
    public static final String SIGNATURE_HEADER = "X-ManagerOS-Signature";

    private RequestSignatureVerifier() {
    }

    public static String sign(String secret, long epochSeconds, String method, String path, byte[] body) {
        String canonical = epochSeconds + "\n" + method.toUpperCase() + "\n" + path + "\n" + sha256Hex(body);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean verify(String secret, long epochSeconds, String method, String path, byte[] body,
                                 String providedSignature) {
        if (providedSignature == null || providedSignature.length() != 64) {
            return false;
        }
        String expected = sign(secret, epochSeconds, method, path, body);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                providedSignature.toLowerCase().getBytes(StandardCharsets.US_ASCII));
    }

    static String sha256Hex(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body == null ? new byte[0] : body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
