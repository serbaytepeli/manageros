package com.manageros.ai.deterministic;

import static org.assertj.core.api.Assertions.assertThat;

import com.manageros.ai.api.Contracts;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class DeterministicCaptureExtractorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 3, 11);

    private static Contracts.CaptureRequest request(String text, String lang) {
        return new Contracts.CaptureRequest(lang, TODAY, "Europe/Istanbul", text,
                List.of(new Contracts.RosterEntry("EMPLOYEE_A", "DEVELOPER", "SENIOR"),
                        new Contracts.RosterEntry("EMPLOYEE_B", "ANALYST", "MID")),
                List.of(new Contracts.LabelledKey("K1", "İletişim", null),
                        new Contracts.LabelledKey("K2", "Problem Çözme", null),
                        new Contracts.LabelledKey("K3", "Kod Kalitesi", "DEVELOPER")),
                List.of(new Contracts.LabelledKey("C1", "Kritik Konular", "CRITICAL_TOPICS"),
                        new Contracts.LabelledKey("C2", "Problemler / Olaylar", "PROBLEMS_INCIDENTS"),
                        new Contracts.LabelledKey("C3", "Proje Durumu", "PROJECT_STATUS"),
                        new Contracts.LabelledKey("C4", "Diğer Konular", "OTHER_TOPICS")),
                List.of());
    }

    @Test
    void splitsMixedTurkishNoteIntoTypedRecords() {
        String text = "EMPLOYEE_A müşteri sunumunu çok iyi anlattı ve kök neden analizini çözdü. "
                + "Cuma gününe kadar EMPLOYEE_B ile gereksinimleri takip et. "
                + "Ödeme servisindeki kesintiyi haftalık toplantı gündemine ekle. "
                + "Yeni CI pipeline'ını canlıya aldık, build süresi %40 azaldı. "
                + "Uzun vadede self-servis raporlama platformu kurabiliriz.";
        List<Contracts.ProposedRecord> records = DeterministicCaptureExtractor.extract(request(text, "tr"));

        assertThat(records).extracting(Contracts.ProposedRecord::type)
                .containsExactly("OBSERVATION", "FOLLOW_UP", "AGENDA_ITEM", "ACHIEVEMENT", "STRATEGIC_IDEA");

        Contracts.ProposedRecord obs = records.get(0);
        assertThat(obs.employeeAlias()).isEqualTo("EMPLOYEE_A");
        assertThat(obs.sentiment()).isEqualTo("POSITIVE");
        assertThat(obs.competencyKeys()).contains("K1", "K2");

        Contracts.ProposedRecord fu = records.get(1);
        assertThat(fu.employeeAlias()).isEqualTo("EMPLOYEE_B");
        assertThat(fu.dueDate()).isEqualTo(LocalDate.of(2026, 3, 13));
        assertThat(fu.dateAmbiguous()).isFalse();

        assertThat(records.get(2).agendaCategoryKey()).isEqualTo("C2");
        assertThat(records.get(3).impactCategories()).isNotEmpty();
        assertThat(records.get(4).timeHorizon()).isEqualTo("ONE_TO_THREE_YEARS");
    }

    @Test
    void vagueDateIsFlaggedNotGuessed() {
        var records = DeterministicCaptureExtractor.extract(request("Gelecek hafta EMPLOYEE_A ile kariyer planını konuşmam lazım.", "tr"));
        assertThat(records).hasSize(1);
        assertThat(records.get(0).type()).isEqualTo("FOLLOW_UP");
        assertThat(records.get(0).dueDate()).isNull();
        assertThat(records.get(0).dateAmbiguous()).isTrue();
        assertThat(records.get(0).dueDateText()).isEqualTo("gelecek hafta");
    }

    @Test
    void ambiguousPersonTokenIsKeptForCore() {
        var records = DeterministicCaptureExtractor.extract(request("AMBIGUOUS_PERSON_1 toplantıya geç kaldı.", "tr"));
        assertThat(records.get(0).type()).isEqualTo("OBSERVATION");
        assertThat(records.get(0).employeeAlias()).isNull();
        assertThat(records.get(0).sourceText()).contains("AMBIGUOUS_PERSON_1");
        assertThat(records.get(0).sentiment()).isEqualTo("NEGATIVE");
    }

    @Test
    void unknownAliasIsNotAccepted() {
        var records = DeterministicCaptureExtractor.extract(request("EMPLOYEE_Z sunumu iyi yaptı.", "tr"));
        assertThat(records.get(0).employeeAlias()).isNull();
    }

    @Test
    void unknownNameWithSuffixIsReportedAsMention() {
        var records = DeterministicCaptureExtractor.extract(request("Zeynep'in raporu çok başarılıydı.", "tr"));
        assertThat(records.get(0).employeeMention()).isEqualTo("Zeynep");
    }

    @Test
    void englishNoteIsSupported() {
        var records = DeterministicCaptureExtractor.extract(request(
                "EMPLOYEE_A missed the deadline for the API review. Remind me to check the release plan tomorrow, it is urgent.", "en"));
        assertThat(records).extracting(Contracts.ProposedRecord::type).containsExactly("OBSERVATION", "FOLLOW_UP");
        assertThat(records.get(0).sentiment()).isEqualTo("NEGATIVE");
        assertThat(records.get(1).dueDate()).isEqualTo(TODAY.plusDays(1));
        assertThat(records.get(1).priority()).isEqualTo("CRITICAL");
    }

    @Test
    void capsNumberOfRecords() {
        String text = "Bunu kontrol et. ".repeat(40);
        assertThat(DeterministicCaptureExtractor.extract(request(text, "tr"))).hasSize(25);
    }
}
