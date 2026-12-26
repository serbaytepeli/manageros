package com.manageros.ai.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ProviderConfigurationTest {

    private static AiServiceProperties props(boolean allowSimulated) {
        return new AiServiceProperties("x".repeat(40), null, "deterministic", "none", allowSimulated, 0, null, null, null);
    }

    @Test
    void simulatedOutputIsRefusedInProdWithoutOptIn() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        assertThatThrownBy(() -> ProviderConfiguration.guardSimulated(props(false), env, true, "setting"))
                .isInstanceOf(IllegalStateException.class);
        assertThatCode(() -> ProviderConfiguration.guardSimulated(props(true), env, true, "setting")).doesNotThrowAnyException();
    }

    @Test
    void simulatedOutputIsAllowedOutsideProd() {
        assertThatCode(() -> ProviderConfiguration.guardSimulated(props(false), new MockEnvironment(), true, "setting"))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsWeakSecretAndUnknownProvider() {
        assertThatThrownBy(() -> new AiServiceProperties("short", null, null, null, false, 0, null, null, null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AiServiceProperties("x".repeat(40), null, "gemini", null, false, 0, null, null, null))
                .isInstanceOf(IllegalStateException.class);
    }
}
