package com.manageros.core.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class NameRedactorTest {

    @Test
    void redactsNamesWithTurkishSuffixes() {
        NameRedactor r = new NameRedactor(List.of("Mehmet Öztürk", "Mehmet"));
        String out = r.redact("Mehmet'in sunumu ve Mehmet Öztürk ile toplantı");
        assertThat(out).doesNotContain("Mehmet").doesNotContain("Öztürk");
        assertThat(r.mentions("Mehmetcan geldi")).isFalse();
        assertThat(r.mentions("mehmet geldi")).isTrue();
    }
}
