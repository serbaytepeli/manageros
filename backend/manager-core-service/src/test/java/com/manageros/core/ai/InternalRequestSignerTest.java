package com.manageros.core.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class InternalRequestSignerTest {

    @Test
    void producesStableHexSignatureCoveringAllParts() {
        byte[] body = "{\"a\":1}".getBytes(StandardCharsets.UTF_8);
        String s = InternalRequestSigner.sign("secret-0123456789abcdef-0123456789", 1700000000L, "post", "/internal/v1/refine", body);
        assertThat(s).hasSize(64).matches("[0-9a-f]+");
        assertThat(InternalRequestSigner.sign("secret-0123456789abcdef-0123456789", 1700000000L, "POST", "/internal/v1/refine", body)).isEqualTo(s);
        assertThat(InternalRequestSigner.sign("secret-0123456789abcdef-0123456789", 1700000001L, "POST", "/internal/v1/refine", body)).isNotEqualTo(s);
        assertThat(InternalRequestSigner.sign("secret-0123456789abcdef-0123456789", 1700000000L, "POST", "/internal/v1/info", body)).isNotEqualTo(s);
        assertThat(InternalRequestSigner.sign("secret-0123456789abcdef-0123456789", 1700000000L, "POST", "/internal/v1/refine",
                "{\"a\":2}".getBytes(StandardCharsets.UTF_8))).isNotEqualTo(s);
    }

    @Test
    void matchesTheAiServiceCanonicalFormat() {
        // Known vector shared with manager-ai-service RequestSignatureVerifier: HMAC-SHA256 over
        // "ts\nMETHOD\npath\nsha256hex(body)". Empty body hash = e3b0c442...b855.
        String expected = hmac("k".repeat(32), "1\nGET\n/internal/v1/info\ne3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        assertThat(InternalRequestSigner.sign("k".repeat(32), 1L, "GET", "/internal/v1/info", new byte[0])).isEqualTo(expected);
    }

    private static String hmac(String key, String data) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return java.util.HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
