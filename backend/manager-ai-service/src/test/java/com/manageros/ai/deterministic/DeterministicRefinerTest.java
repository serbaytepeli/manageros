package com.manageros.ai.deterministic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.manageros.ai.error.AiServiceException;
import org.junit.jupiter.api.Test;

class DeterministicRefinerTest {

    @Test
    void professionalReplacesInformalWords() {
        String out = DeterministicRefiner.refine("Bence sunum çok kötü geçti", "MORE_PROFESSIONAL", "tr");
        assertThat(out).contains("beklentinin altında").doesNotContainIgnoringCase("bence");
    }

    @Test
    void bulletsProduceOneBulletPerSentence() {
        String out = DeterministicRefiner.refine("İlk madde. İkinci madde. Üçüncü madde.", "PRESENTATION_BULLETS", "tr");
        assertThat(out.lines()).hasSize(3).allMatch(l -> l.startsWith("- "));
    }

    @Test
    void removesDefensiveSentences() {
        String out = DeterministicRefiner.refine("Teslim gecikti. Benim suçum değil, bana söylenmedi. Yeni plan hazır.",
                "REMOVE_DEFENSIVE", "tr");
        assertThat(out).doesNotContain("suçum").contains("Yeni plan hazır.");
    }

    @Test
    void removesExaggeration() {
        String out = DeterministicRefiner.refine("He always misses extremely important meetings.", "REMOVE_EXAGGERATION", "en");
        assertThat(out).doesNotContain("always").doesNotContain("extremely");
    }

    @Test
    void preservesAliases() {
        String out = DeterministicRefiner.refine("EMPLOYEE_A başarısız oldu.", "MORE_CONSTRUCTIVE", "tr");
        assertThat(out).contains("EMPLOYEE_A").contains("hedefe henüz ulaşamadı");
    }

    @Test
    void translationIsRefusedRatherThanFaked() {
        assertThatThrownBy(() -> DeterministicRefiner.refine("Merhaba", "TRANSLATE_TR_EN", "tr"))
                .isInstanceOf(AiServiceException.class)
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo("capability-unavailable"));
    }
}
