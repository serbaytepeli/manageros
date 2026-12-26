package com.manageros.ai.deterministic;

import static org.assertj.core.api.Assertions.assertThat;

import com.manageros.ai.api.Contracts;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/**
 * Task versus observation classification of the rule-based engine (fixed "today": Wednesday 16 December 2026).
 * Every sentence is run with several different team-member aliases ({P}); the person must never change the result.
 */
class IntentClassificationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);
    private static final List<String> PEOPLE = List.of("EMPLOYEE_A", "EMPLOYEE_B", "EMPLOYEE_C", "EMPLOYEE_D");

    private static Contracts.ProposedRecord one(String text) {
        List<Contracts.ProposedRecord> records = DeterministicCaptureExtractor.extract(new Contracts.CaptureRequest("tr",
                TODAY, "Europe/Istanbul", text,
                PEOPLE.stream().map(a -> new Contracts.RosterEntry(a, "SOFTWARE_DEVELOPER", "SENIOR")).toList(),
                List.of(), List.of(new Contracts.LabelledKey("C1", "Diğer Konular", "OTHER_TOPICS")), List.of()));
        assertThat(records).as(text).hasSize(1);
        return records.get(0);
    }

    /** Runs the sentence once per alias and checks that type, confidence band and clarifications are identical. */
    private static Contracts.ProposedRecord sameForEveryone(String template) {
        Contracts.ProposedRecord first = null;
        for (String alias : PEOPLE) {
            Contracts.ProposedRecord r = one(template.replace("{P}", "[" + alias + "]"));
            assertThat(r.employeeAlias()).isEqualTo(alias);
            if (first == null) {
                first = r;
            } else {
                assertThat(r.type()).as(template + " for " + alias).isEqualTo(first.type());
                assertThat(r.confidence()).as(template + " for " + alias).isEqualTo(first.confidence());
                assertThat(r.clarifications()).as(template + " for " + alias).isEqualTo(first.clarifications());
                assertThat(r.dueDate()).isEqualTo(first.dueDate());
                assertThat(r.priority()).isEqualTo(first.priority());
            }
        }
        return first;
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{P}'e bir görev oluştur.",
        "{P} cuma gününe kadar ithalat raporunu hazırlasın.",
        "{P}'in yarına kadar SWIFT raporunu göndermesi gerekiyor.",
        "{P}'e ithalat işlemleriyle ilgili görev verdim.",
        "{P} benim için SWIFT raporu göndermeli, konu çok acil ve kritik.",
        "{P}'ten pazartesi gününe kadar dönüş bekliyorum.",
        "{P}'ye bu konuyu yarın hatırlat.",
        "{P} cuma gününe kadar analiz dokümanını tamamlamalı.",
        "{P}'in bu işi tamamlamasını takip et.",
        "{P}'in raporu hazırlaması gerekiyor.",
        "{P} eksik belgeleri cumaya kadar tamamlamalı.",
    })
    void followUpIntent(String template) {
        var r = sameForEveryone(template);
        assertThat(r.type()).as(template).isEqualTo("FOLLOW_UP");
        assertThat(r.clarifications()).as(template).doesNotContain("INTENT_UNCLEAR");
        assertThat(r.confidence()).as(template).isGreaterThanOrEqualTo(0.5);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{P} bugün çok başarılı bir analiz yaptı.",
        "{P} toplantıda oldukça proaktifti.",
        "{P}'in iletişim becerilerini geliştirmesi gerekiyor.",
        "{P} teknik konularda kendisini geliştirmeli.",
        "{P} bugün ekip arkadaşlarına destek oldu.",
        "{P} verdiğim görevi zamanında tamamladı.",
        "{P} toplantılarda daha aktif olmalı.",
        "{P}'in analiz dokümanlarında daha detaylı çalışması gerekiyor.",
    })
    void observationIntent(String template) {
        var r = sameForEveryone(template);
        assertThat(r.type()).as(template).isEqualTo("OBSERVATION");
        assertThat(r.clarifications()).as(template).doesNotContain("INTENT_UNCLEAR");
        assertThat(r.confidence()).as(template).isGreaterThanOrEqualTo(0.5);
        assertThat(r.dueDate()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{P} ithalat raporu.",
        "{P}'nin analiz konusunu geliştirmesi gerekiyor.",
        "{P} SWIFT konusu.",
        "{P} rapor hazırlıyor.",
    })
    void ambiguousIntentAsksTheManager(String template) {
        var r = sameForEveryone(template);
        assertThat(r.type()).isIn("FOLLOW_UP", "OBSERVATION");
        assertThat(r.clarifications()).as(template).contains("INTENT_UNCLEAR");
        // Below the auto-select threshold, and nothing is invented while the intent is open.
        assertThat(r.confidence()).isLessThan(0.5);
        assertThat(r.dueDate()).isNull();
        assertThat(r.priority()).isEqualTo("NORMAL");
        assertThat(r.reminderDate()).isNull();
    }

    @Test
    void sameObligationDifferentObjectGivesDifferentIntent() {
        assertThat(one("[EMPLOYEE_A]'in raporu hazırlaması gerekiyor.").type()).isEqualTo("FOLLOW_UP");
        var feedback = one("[EMPLOYEE_A]'in iletişim becerilerini geliştirmesi gerekiyor.");
        assertThat(feedback.type()).isEqualTo("OBSERVATION");
        assertThat(feedback.sentiment()).isEqualTo("NEGATIVE");
    }

    @Test
    void praiseOfAPersonIsAnObservationNotAnAchievement() {
        var r = one("[EMPLOYEE_B] bugün çok başarılı bir analiz yaptı.");
        assertThat(r.type()).isEqualTo("OBSERVATION");
        assertThat(r.sentiment()).isEqualTo("POSITIVE");
        // An explicit request still records an achievement.
        assertThat(one("SWIFT projesini zamanında tamamladık, bunu başarılarımıza ekle.").type()).isEqualTo("ACHIEVEMENT");
    }

    static Stream<Arguments> extractedFields() {
        return Stream.of(
                Arguments.of("{P} cuma gününe kadar ithalat raporunu hazırlasın.", "İthalat raporunu hazırla", "2026-12-18", "NORMAL"),
                Arguments.of("{P}'in yarına kadar SWIFT raporunu göndermesi gerekiyor.", "SWIFT raporunu gönder", "2026-12-17", "NORMAL"),
                Arguments.of("{P} benim için SWIFT raporu göndermeli, konu çok acil ve kritik.", "SWIFT raporu gönder", null, "CRITICAL"),
                Arguments.of("{P}'ten pazartesi gününe kadar dönüş bekliyorum.", null, "2026-12-21", "NORMAL"),
                Arguments.of("{P}'e ithalat işlemleriyle ilgili görev verdim.", "İthalat işlemlerini tamamla", null, "NORMAL"));
    }

    @ParameterizedTest
    @MethodSource("extractedFields")
    void deadlinesPriorityAndTitles(String template, String title, String due, String priority) {
        var r = sameForEveryone(template);
        if (title != null) {
            assertThat(r.title()).isEqualTo(title);
        }
        assertThat(r.dueDate()).isEqualTo(due == null ? null : LocalDate.parse(due));
        assertThat(r.priority()).isEqualTo(priority);
        assertThat(r.reminderTime()).isNull();
    }

    @Test
    void bareAssignmentAsksForATitleInsteadOfInventingOne() {
        var r = one("[EMPLOYEE_C]'ye bir görev oluştur.");
        assertThat(r.type()).isEqualTo("FOLLOW_UP");
        assertThat(r.title()).isEmpty();
        assertThat(r.clarifications()).contains("TITLE_REQUIRED");
    }

    @Test
    void reminderWithoutTimeKeepsTheDayAndAsksForTheTime() {
        var r = one("[EMPLOYEE_C]'ye bu konuyu yarın hatırlat.");
        assertThat(r.type()).isEqualTo("FOLLOW_UP");
        assertThat(r.reminderDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(r.reminderTime()).isNull();
        assertThat(r.clarifications()).contains("REMINDER_TIME_REQUIRED");
    }

    @Test
    void waitingForResponseIsAFollowUp() {
        var r = one("[EMPLOYEE_D]'den onay bekliyorum.");
        assertThat(r.type()).isEqualTo("FOLLOW_UP");
        assertThat(r.clarifications()).doesNotContain("INTENT_UNCLEAR");
    }

    @Test
    void unknownPersonUsesTheSameRules() {
        var task = one("Zeynep'e ithalat raporunu cumaya kadar hazırlaması için görev verdim.");
        assertThat(task.type()).isEqualTo("FOLLOW_UP");
        assertThat(task.employeeMention()).isEqualTo("Zeynep");
        var obs = one("Zeynep'in iletişim becerilerini geliştirmesi gerekiyor.");
        assertThat(obs.type()).isEqualTo("OBSERVATION");
    }

    @Test
    void clauseFinalNounsAreNotMistakenForPastTense() {
        assertThat(IntentClassifier.pastPerformance("ahmet ile toplanti")).isFalse();
        assertThat(IntentClassifier.pastPerformance("ahmet analiz yapti")).isTrue();
        assertThat(IntentClassifier.pastPerformance("gorev verdim")).isFalse();
    }
}
