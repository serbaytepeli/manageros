package com.manageros.core.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.manageros.core.common.crypto.EncryptionProperties;
import com.manageros.core.common.crypto.FieldEncryptionService;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FieldEncryptionServiceTest {

    private static String key(char c) {
        return Base64.getEncoder().encodeToString(String.valueOf(c).repeat(32).getBytes());
    }

    private final FieldEncryptionService v1 = new FieldEncryptionService(new EncryptionProperties("k1", Map.of("k1", key('a'))));

    @Test
    void roundTripsAndUsesRandomNonce() {
        String a = v1.encrypt("Gizli gözlem — çok önemli");
        String b = v1.encrypt("Gizli gözlem — çok önemli");
        assertThat(a).startsWith("enc:v1:k1:").isNotEqualTo(b).doesNotContain("Gizli");
        assertThat(v1.decrypt(a)).isEqualTo("Gizli gözlem — çok önemli");
        assertThat(v1.encrypt(null)).isNull();
    }

    @Test
    void tamperingIsDetected() {
        String enc = v1.encrypt("text");
        byte[] raw = Base64.getDecoder().decode(enc.substring("enc:v1:k1:".length()));
        raw[raw.length - 1] ^= 1;
        String tampered = "enc:v1:k1:" + Base64.getEncoder().encodeToString(raw);
        assertThatThrownBy(() -> v1.decrypt(tampered)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void keyIdIsAuthenticated() {
        FieldEncryptionService both = new FieldEncryptionService(new EncryptionProperties("k1", Map.of("k1", key('a'), "k2", key('a'))));
        String enc = both.encrypt("text");
        String relabelled = enc.replace("enc:v1:k1:", "enc:v1:k2:");
        assertThatThrownBy(() -> both.decrypt(relabelled)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void rotationKeepsOldKeyReadable() {
        String old = v1.encrypt("legacy");
        FieldEncryptionService rotated = new FieldEncryptionService(new EncryptionProperties("k2", Map.of("k1", key('a'), "k2", key('b'))));
        assertThat(rotated.decrypt(old)).isEqualTo("legacy");
        assertThat(rotated.isActiveKey(old)).isFalse();
        assertThat(rotated.encrypt("new")).startsWith("enc:v1:k2:");
    }

    @Test
    void rejectsShortKeys() {
        assertThatThrownBy(() -> new FieldEncryptionService(new EncryptionProperties("k1",
                Map.of("k1", Base64.getEncoder().encodeToString(new byte[16]))))).isInstanceOf(IllegalStateException.class);
    }
}
