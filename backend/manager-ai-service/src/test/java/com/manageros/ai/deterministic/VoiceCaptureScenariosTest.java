package com.manageros.ai.deterministic;

import static org.assertj.core.api.Assertions.assertThat;

import com.manageros.ai.api.Contracts;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The voice-first acceptance scenarios against the rule-based engine, with a fixed "today" (Wednesday
 * 16 December 2026). Names are already pseudonymised by the core: Ahmet = EMPLOYEE_A, Mehmet = EMPLOYEE_B,
 * Ayşe = EMPLOYEE_C.
 */
class VoiceCaptureScenariosTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);

    private static List<Contracts.ProposedRecord> extract(String text, Contracts.FollowUpRef... open) {
        return DeterministicCaptureExtractor.extract(new Contracts.CaptureRequest("tr", TODAY, "Europe/Istanbul", text,
                List.of(new Contracts.RosterEntry("EMPLOYEE_A", "SOFTWARE_DEVELOPER", "SENIOR"),
                        new Contracts.RosterEntry("EMPLOYEE_B", "SOFTWARE_DEVELOPER", "MID"),
                        new Contracts.RosterEntry("EMPLOYEE_C", "BUSINESS_ANALYST", "SENIOR")),
                List.of(),
                List.of(new Contracts.LabelledKey("C1", "Kritik Konular", "CRITICAL_TOPICS"),
                        new Contracts.LabelledKey("C2", "Diğer Konular", "OTHER_TOPICS")),
                List.of(open)));
    }

    @Test
    void primaryScenarioCreatesATaskForAhmetDueFriday() {
        var records = extract("[EMPLOYEE_A] ithalat işlemleriyle ilgili cumaya kadar bitirmesi gereken bir görev verdim.");
        assertThat(records).hasSize(1);
        var r = records.get(0);
        assertThat(r.type()).isEqualTo("FOLLOW_UP");
        assertThat(r.employeeAlias()).isEqualTo("EMPLOYEE_A");
        assertThat(r.title()).isEqualTo("İthalat işlemlerini tamamla");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2026, 12, 18));
        assertThat(r.priority()).isEqualTo("NORMAL");
        assertThat(r.reminderDate()).isNull();
        assertThat(r.reminderTime()).isNull();
        assertThat(r.description()).isNull();
        assertThat(r.clarifications()).isEmpty();
        assertThat(r.confidence()).isGreaterThanOrEqualTo(0.5);
    }

    @Test
    void taskWithMondayDeadline() {
        var r = extract("[EMPLOYEE_B] test senaryolarını hazırlaması için pazartesiye kadar süre verdim.").get(0);
        assertThat(r.type()).isEqualTo("FOLLOW_UP");
        assertThat(r.employeeAlias()).isEqualTo("EMPLOYEE_B");
        assertThat(r.title()).isEqualTo("Test senaryolarını hazırla");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2026, 12, 21));
    }

    @Test
    void taskWithExplicitReminder() {
        var r = extract("[EMPLOYEE_A] cuma günü ithalat işlemlerini tamamlasın, perşembe sabahı saat dokuzda bana hatırlat.").get(0);
        assertThat(r.type()).isEqualTo("FOLLOW_UP");
        assertThat(r.title()).isEqualTo("İthalat işlemlerini tamamla");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2026, 12, 18));
        assertThat(r.reminderDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(r.reminderTime()).isEqualTo("09:00");
        assertThat(r.clarifications()).isEmpty();
    }

    @Test
    void reminderWithoutTimeIsNeverInvented() {
        var r = extract("[EMPLOYEE_A] cuma günü raporu göndersin, perşembe bana hatırlat.").get(0);
        assertThat(r.reminderTime()).isNull();
        // The day the manager said is kept so the app only has to ask for the time; the time is never guessed.
        assertThat(r.reminderDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(r.reminderText()).contains("perşembe");
        assertThat(r.clarifications()).contains("REMINDER_TIME_REQUIRED");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2026, 12, 18));
    }

    @Test
    void criticalTaskFromTwoSentences() {
        var records = extract("[EMPLOYEE_C] SWIFT analizini yarına kadar tamamlaması gerekiyor. Kritik bir konu.");
        assertThat(records).hasSize(1);
        var r = records.get(0);
        assertThat(r.type()).isEqualTo("FOLLOW_UP");
        assertThat(r.employeeAlias()).isEqualTo("EMPLOYEE_C");
        assertThat(r.title()).isEqualTo("SWIFT analizini tamamla");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(r.priority()).isEqualTo("CRITICAL");
    }

    @Test
    void positiveObservation() {
        var r = extract("[EMPLOYEE_B] bugün toplantıda çok proaktif davrandı.").get(0);
        assertThat(r.type()).isEqualTo("OBSERVATION");
        assertThat(r.employeeAlias()).isEqualTo("EMPLOYEE_B");
        assertThat(r.sentiment()).isEqualTo("POSITIVE");
        assertThat(r.dueDate()).isNull();
    }

    @Test
    void developmentObservation() {
        var r = extract("[EMPLOYEE_C] analiz dokümanlarında daha detaylı çalışması gerekiyor.").get(0);
        assertThat(r.type()).isEqualTo("OBSERVATION");
        assertThat(r.employeeAlias()).isEqualTo("EMPLOYEE_C");
        assertThat(r.sentiment()).isEqualTo("NEGATIVE");
    }

    @Test
    void completesTheMatchingOpenFollowUp() {
        var r = extract("Lisans yenileme onayı tamamlandı.",
                new Contracts.FollowUpRef("F1", "Lisans yenileme onayı", null, LocalDate.of(2026, 12, 20)),
                new Contracts.FollowUpRef("F2", "Sprint retrosu", null, null)).get(0);
        assertThat(r.type()).isEqualTo("COMPLETE_FOLLOW_UP");
        assertThat(r.targetFollowUpKey()).isEqualTo("F1");
        assertThat(r.clarifications()).isEmpty();
    }

    @Test
    void completionWithoutAMatchAsksInsteadOfGuessing() {
        var r = extract("Lisans yenileme onayı tamamlandı.",
                new Contracts.FollowUpRef("F2", "Sprint retrosu", null, null)).get(0);
        assertThat(r.type()).isNotEqualTo("COMPLETE_FOLLOW_UP");
    }

    @Test
    void reschedulesTheMatchingTaskOfThatPerson() {
        var r = extract("[EMPLOYEE_A] ithalat işlemleri görevini pazartesiye ötele.",
                new Contracts.FollowUpRef("F1", "İthalat işlemlerini tamamla", "EMPLOYEE_A", LocalDate.of(2026, 12, 18)),
                new Contracts.FollowUpRef("F2", "İthalat raporunu gözden geçir", "EMPLOYEE_B", null)).get(0);
        assertThat(r.type()).isEqualTo("RESCHEDULE_FOLLOW_UP");
        assertThat(r.targetFollowUpKey()).isEqualTo("F1");
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2026, 12, 21));
    }

    @Test
    void ambiguousRescheduleListsCandidates() {
        var r = extract("İthalat görevini pazartesiye ertele.",
                new Contracts.FollowUpRef("F1", "İthalat işlemlerini tamamla", "EMPLOYEE_A", null),
                new Contracts.FollowUpRef("F2", "İthalat beyannamesi", "EMPLOYEE_B", null)).get(0);
        assertThat(r.type()).isEqualTo("RESCHEDULE_FOLLOW_UP");
        assertThat(r.targetFollowUpKey()).isNull();
        assertThat(r.candidateFollowUpKeys()).containsExactlyInAnyOrder("F1", "F2");
        assertThat(r.clarifications()).contains("AMBIGUOUS_FOLLOW_UP");
    }

    @Test
    void achievementWinsOverCompletion() {
        var r = extract("SWIFT projesini zamanında tamamladık, bunu başarılarımıza ekle.",
                new Contracts.FollowUpRef("F1", "SWIFT projesi test planı", null, null)).get(0);
        assertThat(r.type()).isEqualTo("ACHIEVEMENT");
        assertThat(r.title()).isEqualTo("SWIFT projesini zamanında tamamladık");
    }

    @Test
    void agendaItemWithoutContextAsksForTheTopic() {
        var r = extract("Bu konuyu haftalık direktör toplantımın kritik konularına ekle.").get(0);
        assertThat(r.type()).isEqualTo("AGENDA_ITEM");
        assertThat(r.title()).isEmpty();
        assertThat(r.clarifications()).contains("CONTEXT_REQUIRED");
        assertThat(r.agendaCategoryKey()).isEqualTo("C1");
    }

    @Test
    void agendaItemTakesTheTopicFromThePreviousSentence() {
        var records = extract("Ödeme servisinde tekrarlayan kesinti yaşanıyor. "
                + "Bu konuyu haftalık direktör toplantımın kritik konularına ekle.");
        var agenda = records.get(records.size() - 1);
        assertThat(agenda.type()).isEqualTo("AGENDA_ITEM");
        assertThat(agenda.title()).isEqualTo(records.get(0).title());
        assertThat(agenda.clarifications()).doesNotContain("CONTEXT_REQUIRED");
    }

    @Test
    void multipleRecordsFromOneInput() {
        var records = extract("[EMPLOYEE_A] cuma gününe kadar ithalat işlemlerini tamamlasın. "
                + "[EMPLOYEE_B] bugün toplantıda çok iyi performans gösterdi.");
        assertThat(records).extracting(Contracts.ProposedRecord::type).containsExactly("FOLLOW_UP", "OBSERVATION");
        assertThat(records.get(0).employeeAlias()).isEqualTo("EMPLOYEE_A");
        assertThat(records.get(0).dueDate()).isEqualTo(LocalDate.of(2026, 12, 18));
        assertThat(records.get(0).title()).isEqualTo("İthalat işlemlerini tamamla");
        assertThat(records.get(1).employeeAlias()).isEqualTo("EMPLOYEE_B");
        assertThat(records.get(1).sentiment()).isEqualTo("POSITIVE");
    }

    @Test
    void unknownPersonIsReportedNotGuessed() {
        var r = extract("Zeynep'e raporu cumaya kadar hazırlaması için süre verdim.").get(0);
        assertThat(r.employeeAlias()).isNull();
        assertThat(r.employeeMention()).isEqualTo("Zeynep");
    }

    @Test
    void reminderParserHandlesCommonTurkishTimes() {
        assertThat(ReminderParser.time("saat 9'da")).isEqualTo(LocalTime.of(9, 0));
        assertThat(ReminderParser.time("aksam saat yedide")).isEqualTo(LocalTime.of(19, 0));
        assertThat(ReminderParser.time("14:30")).isEqualTo(LocalTime.of(14, 30));
        assertThat(ReminderParser.time("saat on bucukta")).isEqualTo(LocalTime.of(10, 30));
        assertThat(ReminderParser.time("ogleden sonra ikide")).isEqualTo(LocalTime.of(14, 0));
        assertThat(ReminderParser.time("persembe sabahi")).isNull();
    }

    @Test
    void reminderClauseWithoutComma() {
        ReminderParser.Reminder r = ReminderParser.parse(
                "EMPLOYEE_A cuma günü raporu göndersin perşembe sabahı saat dokuzda bana hatırlat", TODAY);
        assertThat(r).isNotNull();
        assertThat(r.date()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(r.time()).isEqualTo(LocalTime.of(9, 0));
        assertThat(r.text()).startsWith("perşembe");
    }
}
