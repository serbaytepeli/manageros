package com.manageros.ai.deterministic;

import static org.assertj.core.api.Assertions.assertThat;

import com.manageros.ai.api.Contracts;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/**
 * Natural, multi-sentence Turkish notes read as a whole (the default "today" is Saturday 26 December 2026).
 * Names are pseudonymised by the core before this engine sees them; the tests use several aliases so that the
 * person never decides the result.
 */
class NaturalCaptureTest {

    private static final LocalDate SATURDAY = LocalDate.of(2026, 12, 26);
    private static final List<String> PEOPLE = List.of("EMPLOYEE_A", "EMPLOYEE_B", "EMPLOYEE_C");

    private static List<Contracts.ProposedRecord> extract(String text, LocalDate today) {
        return DeterministicCaptureExtractor.extract(new Contracts.CaptureRequest("tr", today, "Europe/Istanbul", text,
                PEOPLE.stream().map(a -> new Contracts.RosterEntry(a, "SOFTWARE_DEVELOPER", "SENIOR")).toList(),
                List.of(), List.of(new Contracts.LabelledKey("C1", "Diğer Konular", "OTHER_TOPICS")), List.of()));
    }

    private static Contracts.ProposedRecord one(String text, LocalDate today) {
        List<Contracts.ProposedRecord> records = extract(text, today);
        assertThat(records).as(text).hasSize(1);
        return records.get(0);
    }

    private static Contracts.ProposedRecord one(String text) {
        return one(text, SATURDAY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"EMPLOYEE_A", "EMPLOYEE_B", "EMPLOYEE_C"})
    void relatedSentencesBecomeOneTaskWithDeadlineReminderAndPriority(String alias) {
        var r = one("[" + alias + "]'e ithalat işlemleriyle ilgili bir görev verdim. Son gün olarak cumayı verdim. "
                + "Perşembe günü bana hatırlat. Konu çok kritik.");
        assertThat(r.type()).isEqualTo("FOLLOW_UP");
        assertThat(r.employeeAlias()).isEqualTo(alias);
        assertThat(r.title()).isEqualTo("İthalat işlemlerini tamamla");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(r.reminderDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        // No time was said: the core applies the manager's default reminder time; nothing is invented here.
        assertThat(r.reminderTime()).isNull();
        assertThat(r.clarifications()).containsExactly("REMINDER_TIME_REQUIRED");
        assertThat(r.priority()).isEqualTo("CRITICAL");
        assertThat(r.confidence()).isGreaterThanOrEqualTo(0.8);
    }

    @Test
    void dictationWithoutPunctuationOrCapitalsGivesTheSameTask() {
        var r = one("[EMPLOYEE_A]'e ithalat işlemleriyle ilgili bir görev verdim son gün olarak cumayı verdim "
                + "perşembe günü bana hatırlat konu çok kritik");
        assertThat(r.title()).isEqualTo("İthalat işlemlerini tamamla");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(r.reminderDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(r.priority()).isEqualTo("CRITICAL");
    }

    @Test
    void scenario1DeadlineInTheSameSentence() {
        var r = one("[EMPLOYEE_A]'e ithalat işlemlerini cumaya kadar bitirme görevi verdim.");
        assertThat(r.type()).isEqualTo("FOLLOW_UP");
        assertThat(r.title()).isEqualTo("İthalat işlemlerini tamamla");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(r.reminderDate()).isNull();
        assertThat(r.clarifications()).isEmpty();
    }

    @Test
    void scenario2DeadlineInAFollowOnSentence() {
        var r = one("[EMPLOYEE_A]'e ithalat raporunu hazırlama görevi verdim. Son gün cuma.");
        assertThat(r.type()).isEqualTo("FOLLOW_UP");
        assertThat(r.title()).isEqualTo("İthalat raporunu hazırla");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(r.clarifications()).isEmpty();
    }

    @Test
    void scenario3PriorityInAFollowOnSentence() {
        var r = one("[EMPLOYEE_C] SWIFT analizini yarına kadar tamamlasın. Bu konu kritik.");
        assertThat(r.employeeAlias()).isEqualTo("EMPLOYEE_C");
        assertThat(r.title()).isEqualTo("SWIFT analizini tamamla");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2026, 12, 27));
        assertThat(r.priority()).isEqualTo("CRITICAL");
    }

    @Test
    void scenario4DeadlineAndReminderAreNotMixedUp() {
        var r = one("[EMPLOYEE_B] pazartesiye kadar test raporunu hazırlasın. Pazar günü bana hatırlat.");
        assertThat(r.title()).isEqualTo("Test raporunu hazırla");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThat(r.reminderDate()).isEqualTo(LocalDate.of(2026, 12, 27));
    }

    @Test
    void scenario5PraiseIsAnObservationNotATask() {
        var r = one("[EMPLOYEE_A] bugün toplantıda çok proaktif davrandı.");
        assertThat(r.type()).isEqualTo("OBSERVATION");
        assertThat(r.sentiment()).isEqualTo("POSITIVE");
        assertThat(r.dueDate()).isNull();
        assertThat(r.reminderDate()).isNull();
    }

    @Test
    void scenario6TwoPeopleInOneSentenceGetTwoIndependentTasks() {
        var records = extract("[EMPLOYEE_A]'e ithalat raporunu, [EMPLOYEE_C]'ye SWIFT analizini atadım.", SATURDAY);
        assertThat(records).hasSize(2);
        assertThat(records).extracting(Contracts.ProposedRecord::type).containsOnly("FOLLOW_UP");
        assertThat(records).extracting(Contracts.ProposedRecord::employeeAlias).containsExactly("EMPLOYEE_A", "EMPLOYEE_C");
        assertThat(records).extracting(Contracts.ProposedRecord::title)
                .containsExactly("İthalat raporunu tamamla", "SWIFT analizini tamamla");
        assertThat(records).allSatisfy(r -> assertThat(r.clarifications()).doesNotContain("INTENT_UNCLEAR"));
    }

    @Test
    void independentTasksStaySeparateWhileFollowOnSentencesMerge() {
        var records = extract("[EMPLOYEE_A]'e ithalat işlemleriyle ilgili bir görev verdim. Son gün cuma. "
                + "[EMPLOYEE_B]'ye SWIFT analizini yarına kadar tamamlamasını söyledim.", SATURDAY);
        assertThat(records).hasSize(2);
        assertThat(records.get(0).employeeAlias()).isEqualTo("EMPLOYEE_A");
        assertThat(records.get(0).dueDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(records.get(1).employeeAlias()).isEqualTo("EMPLOYEE_B");
        assertThat(records.get(1).dueDate()).isEqualTo(LocalDate.of(2026, 12, 27));
    }

    @Test
    void peopleNamedTogetherAreNotSplit() {
        var records = extract("[EMPLOYEE_A] ve [EMPLOYEE_B] toplantıda çok iyiydi.", SATURDAY);
        assertThat(records).hasSize(1);
        assertThat(records.get(0).type()).isEqualTo("OBSERVATION");
    }

    @Test
    void aFollowOnPrioritySentenceAfterAnObservationDoesNotCreateATask() {
        var records = extract("[EMPLOYEE_A] bugün toplantıda çok proaktif davrandı. Bu çok önemli.", SATURDAY);
        assertThat(records).hasSize(1);
        assertThat(records.get(0).type()).isEqualTo("OBSERVATION");
    }

    @Test
    void aReminderAfterAnObservationIsReadOnItsOwn() {
        var records = extract("[EMPLOYEE_A] sunumda zorlandı. Pazartesi bana hatırlat.", SATURDAY);
        assertThat(records).extracting(Contracts.ProposedRecord::type).contains("OBSERVATION");
    }

    /** Every listed phrase, said on Saturday 26 December 2026 in the manager's time zone. */
    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', value = {
        "Cuma                        | 2027-01-01",
        "Cumaya kadar                | 2027-01-01",
        "Cuma'yı son gün olarak verdim | 2027-01-01",
        "Son gün cuma                | 2027-01-01",
        "Cuma günü bitirsin          | 2027-01-01",
        "Yarın                       | 2026-12-27",
        "Yarına kadar                | 2026-12-27",
        "Pazartesi teslim etsin      | 2026-12-28",
        "Üç gün içerisinde           | 2026-12-29",
        "İki hafta sonra             | 2027-01-09",
        "Ay sonuna kadar             | 2026-12-31",
        "Önümüzdeki çarşamba         | 2026-12-30",
        "15 Ocak'a kadar             | 2027-01-15",
    })
    void dateExpressionsInTheSameSentence(String phrase, String expected) {
        var r = one("[EMPLOYEE_A]'e ithalat raporunu hazırlama görevi verdim, " + phrase.strip() + ".");
        assertThat(r.type()).isEqualTo("FOLLOW_UP");
        assertThat(r.dueDate()).as(phrase).isEqualTo(LocalDate.parse(expected));
        assertThat(r.clarifications()).as(phrase).doesNotContain("AMBIGUOUS_DATE");
        assertThat(r.title()).isEqualTo("İthalat raporunu hazırla");
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', value = {
        "Son gün olarak cumayı verdim. | 2027-01-01",
        "Son gün cuma.                 | 2027-01-01",
        "Cuma günü bitirsin.           | 2027-01-01",
        "Pazartesi teslim etsin.       | 2026-12-28",
        "Üç gün içerisinde.            | 2026-12-29",
        "15 Ocak'a kadar.              | 2027-01-15",
    })
    void dateExpressionsInAFollowOnSentence(String sentence, String expected) {
        var r = one("[EMPLOYEE_B]'ye ithalat raporunu hazırlama görevi verdim. " + sentence.strip());
        assertThat(r.dueDate()).as(sentence).isEqualTo(LocalDate.parse(expected));
        assertThat(r.title()).isEqualTo("İthalat raporunu hazırla");
    }

    @ParameterizedTest(name = "{1} on {0} → {2}")
    @CsvSource(delimiter = '|', value = {
        // Year end
        "2026-12-31 | yarına kadar     | 2027-01-01",
        "2026-12-30 | cumaya kadar     | 2027-01-01",
        "2026-12-31 | ay sonuna kadar  | 2026-12-31",
        "2026-12-29 | üç gün içinde    | 2027-01-01",
        "2026-12-20 | iki hafta sonra  | 2027-01-03",
        "2026-12-28 | 2 Ocak'a kadar   | 2027-01-02",
        // Month end
        "2027-01-31 | yarın            | 2027-02-01",
        "2027-02-27 | üç gün içinde    | 2027-03-02",
        // Same day: a weekday said on that weekday means today
        "2027-01-01 | cumaya kadar     | 2027-01-01",
        "2027-01-01 | bugün            | 2027-01-01",
    })
    void yearAndMonthBoundariesAndSameDayDeadlines(String today, String phrase, String expected) {
        var r = one("[EMPLOYEE_C] raporu " + phrase.strip() + " hazırlasın.", LocalDate.parse(today));
        assertThat(r.dueDate()).isEqualTo(LocalDate.parse(expected));
    }

    @Test
    void suffixesApostrophesAndCaseVariantsAreUnderstood() {
        assertThat(one("[EMPLOYEE_A]'e ithalat raporunu hazırlama görevi verdim. son gün CUMA").dueDate())
                .isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(one("[EMPLOYEE_A]’e ithalat raporunu hazırlama görevi verdim. Cuma’ya kadar.").dueDate())
                .isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(one("[EMPLOYEE_A] raporu Pazartesiye kadar hazırlasın").dueDate())
                .isEqualTo(LocalDate.of(2026, 12, 28));
    }

    @Test
    void aReminderClauseInDictationTakesOnlyTheDayNextToIt() {
        var r = one("[EMPLOYEE_A] raporu hazırlasın son gün cuma perşembe bana hatırlat");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(r.reminderDate()).isEqualTo(LocalDate.of(2026, 12, 31));
    }

    @Test
    void aReminderWithATimeInAFollowOnSentenceIsComplete() {
        var r = one("[EMPLOYEE_A]'e yarına kadar sunum hazırlamasını söyledim. Yarın sabah dokuzda bana hatırlat.");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2026, 12, 27));
        assertThat(r.reminderDate()).isEqualTo(LocalDate.of(2026, 12, 27));
        assertThat(r.reminderTime()).isEqualTo("09:00");
        assertThat(r.clarifications()).isEmpty();
    }

    @Test
    void lightVerbTitlesReadAsImperatives() {
        assertThat(one("[EMPLOYEE_A] raporu pazartesi teslim etsin.").title()).isEqualTo("Raporu teslim et");
    }
}
