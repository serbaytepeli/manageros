package com.manageros.ai.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.manageros.ai.api.Contracts;
import com.manageros.ai.error.AiServiceException;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class OutputValidatorTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private Contracts.CaptureRequest captureRequest() {
        return new Contracts.CaptureRequest("tr", LocalDate.of(2026, 3, 11), "Europe/Istanbul", "x",
                List.of(new Contracts.RosterEntry("EMPLOYEE_A", "DEVELOPER", "SENIOR")),
                List.of(new Contracts.LabelledKey("K1", "İletişim", null)),
                List.of(new Contracts.LabelledKey("C1", "Kritik", "CRITICAL_TOPICS")), List.of());
    }

    @Test
    void captureDropsUnknownTypesAndStripsUnknownKeys() throws Exception {
        JsonNode root = mapper.readTree("""
                {"records":[
                  {"type":"OBSERVATION","sourceText":"s","title":"t","description":null,"employeeAlias":"EMPLOYEE_Q",
                   "employeeMention":null,"sentiment":"GREAT","competencyKeys":["K1","K99"],"dueDate":null,"dueDateText":null,
                   "dateAmbiguous":false,"priority":"URGENT","projectReference":null,"impactCategories":["MADE_UP"],
                   "agendaCategoryKey":"C9","timeHorizon":"FOREVER","confidence":7,"clarifications":["AMBIGUOUS_DATE","HACK"]},
                  {"type":"PROMOTION","title":"x"},
                  {"type":"FOLLOW_UP","title":"f","dueDate":"not-a-date","dateAmbiguous":false,"confidence":0.9}
                ]}""");
        List<Contracts.ProposedRecord> out = OutputValidator.capture(root, captureRequest());
        assertThat(out).hasSize(2);
        Contracts.ProposedRecord r = out.get(0);
        assertThat(r.employeeAlias()).isNull();
        assertThat(r.sentiment()).isNull();
        assertThat(r.competencyKeys()).containsExactly("K1");
        assertThat(r.priority()).isEqualTo("NORMAL");
        assertThat(r.impactCategories()).isEmpty();
        assertThat(r.agendaCategoryKey()).isNull();
        assertThat(r.timeHorizon()).isNull();
        assertThat(r.confidence()).isEqualTo(1.0);
        assertThat(r.clarifications()).containsExactly("AMBIGUOUS_DATE");
        assertThat(out.get(1).dueDate()).isNull();
        assertThat(out.get(1).dateAmbiguous()).isTrue();
    }

    @Test
    void captureWithoutRecordsIsInvalid() throws Exception {
        assertThatThrownBy(() -> OutputValidator.capture(mapper.readTree("{\"items\":[]}"), captureRequest()))
                .isInstanceOf(AiServiceException.class);
    }

    private Contracts.ReportRequest reportRequest() throws Exception {
        return new Contracts.ReportRequest("STRATEGY_ANALYSIS", "EXECUTIVE_PITCH", "en", null, null, null, null,
                mapper.readTree("{\"idea\":{\"ref\":\"S1\",\"title\":\"x\"}}"));
    }

    @Test
    void reportRejectsReferencesNotInContext() throws Exception {
        JsonNode root = mapper.readTree("""
                {"title":"T","sections":[{"key":"pitch","content":"Do it [S1] [O7]"},{"key":"why_now","content":"a"},
                 {"key":"expected_outcomes","content":"b"},{"key":"ask","content":"c"}],
                 "references":["S1"],"warnings":[],"clarificationQuestions":[]}""");
        assertThatThrownBy(() -> OutputValidator.report(root, reportRequest()))
                .isInstanceOf(AiServiceException.class)
                .satisfies(e -> assertThat(((AiServiceException) e).code()).isEqualTo("ai-invalid-reference"));
    }

    @Test
    void reportRequiresAllSectionsAndDropsExtras() throws Exception {
        JsonNode missing = mapper.readTree("""
                {"title":"T","sections":[{"key":"pitch","content":"x"}],"references":[],"warnings":[],"clarificationQuestions":[]}""");
        assertThatThrownBy(() -> OutputValidator.report(missing, reportRequest())).isInstanceOf(AiServiceException.class);

        JsonNode ok = mapper.readTree("""
                {"title":"","sections":[{"key":"pitch","content":"P [S1]"},{"key":"why_now","content":"a"},
                 {"key":"expected_outcomes","content":"b"},{"key":"ask","content":"c"},{"key":"ranking","content":"EMPLOYEE_A is #1"}],
                 "references":["S1","Z5"],"warnings":["w"],"clarificationQuestions":[]}""");
        Contracts.ReportResponse r = OutputValidator.report(ok, reportRequest());
        assertThat(r.sections()).extracting(Contracts.Section::key).containsExactly("pitch", "why_now", "expected_outcomes", "ask");
        assertThat(r.sections().get(0).heading()).isEqualTo("Pitch");
        assertThat(r.references()).containsExactly("S1");
        assertThat(r.title()).isEqualTo("Strategy analysis");
    }

    @Test
    void refineRequiresText() throws Exception {
        assertThatThrownBy(() -> OutputValidator.refine(mapper.readTree("{\"text\":\"  \"}"))).isInstanceOf(AiServiceException.class);
        assertThat(OutputValidator.refine(mapper.readTree("{\"text\":\" ok \"}"))).isEqualTo("ok");
    }

    private Contracts.CaptureRequest voiceRequest() {
        return new Contracts.CaptureRequest("tr", LocalDate.of(2026, 12, 16), "Europe/Istanbul", "x",
                List.of(new Contracts.RosterEntry("EMPLOYEE_A", "DEVELOPER", "SENIOR")), List.of(), List.of(),
                List.of(new Contracts.FollowUpRef("F1", "Lisans yenileme onayı", null, null)));
    }

    private static String record(String fields) {
        String base = """
                "sourceText":"s","title":"t","description":null,"employeeAlias":"EMPLOYEE_A","employeeMention":null,
                "sentiment":null,"competencyKeys":[],"dueDate":null,"dueDateText":null,"dateAmbiguous":false,
                "priority":"NORMAL","projectReference":null,"impactCategories":[],"agendaCategoryKey":null,
                "timeHorizon":null,"confidence":0.9,"clarifications":[],"reminderText":null,"reminderDate":null,
                "reminderTime":null,"targetFollowUpKey":null,"candidateFollowUpKeys":[]""";
        return "{\"records\":[{" + fields + "," + base.replaceAll("\\s*\\n\\s*", "") + "}]}";
    }

    @Test
    void unclearIntentFromTheModelIsKeptForTheManager() throws Exception {
        JsonNode root = mapper.readTree(record("\"type\":\"OBSERVATION\"")
                .replace("\"confidence\":0.9,\"clarifications\":[]",
                        "\"confidence\":0.4,\"clarifications\":[\"INTENT_UNCLEAR\",\"MADE_UP_CODE\"]"));
        var r = OutputValidator.capture(root, voiceRequest()).get(0);
        assertThat(r.clarifications()).contains("INTENT_UNCLEAR").doesNotContain("MADE_UP_CODE");
    }

    @Test
    void relativeDueDatesAreResolvedByTheDateEngineNotTheModel() throws Exception {
        // The model computed the wrong Friday; the verbatim words win.
        JsonNode root = mapper.readTree(record("\"type\":\"FOLLOW_UP\",\"dueDate\":\"2026-12-25\",\"dueDateText\":\"cumaya kadar\"")
                .replace(",\"dueDate\":null,\"dueDateText\":null", ""));
        var r = OutputValidator.capture(root, voiceRequest()).get(0);
        assertThat(r.dueDate()).isEqualTo(LocalDate.of(2026, 12, 18));
        assertThat(r.dateAmbiguous()).isFalse();
    }

    @Test
    void reminderTimeIsNeverTakenFromTheModelWhenTheManagerDidNotSayIt() throws Exception {
        JsonNode root = mapper.readTree(record("\"type\":\"FOLLOW_UP\",\"reminderText\":\"perşembe sabahı\","
                + "\"reminderDate\":\"2026-12-17\",\"reminderTime\":\"09:00\"")
                .replace(",\"reminderText\":null,\"reminderDate\":null,\"reminderTime\":null", ""));
        var r = OutputValidator.capture(root, voiceRequest()).get(0);
        assertThat(r.reminderTime()).isNull();
        // The day comes from the manager's words ("perşembe" = 17 Dec), never the model's time "09:00".
        assertThat(r.reminderDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(r.clarifications()).contains("REMINDER_TIME_REQUIRED");
    }

    @Test
    void explicitReminderIsResolved() throws Exception {
        JsonNode root = mapper.readTree(record("\"type\":\"FOLLOW_UP\",\"reminderText\":\"perşembe sabahı saat dokuzda\","
                + "\"reminderDate\":null,\"reminderTime\":null")
                .replace(",\"reminderText\":null,\"reminderDate\":null,\"reminderTime\":null", ""));
        var r = OutputValidator.capture(root, voiceRequest()).get(0);
        assertThat(r.reminderDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(r.reminderTime()).isEqualTo("09:00");
    }

    @Test
    void followUpKeysOutsideTheCatalogueAreRejected() throws Exception {
        JsonNode root = mapper.readTree(record("\"type\":\"COMPLETE_FOLLOW_UP\",\"targetFollowUpKey\":\"F99\"")
                .replace(",\"targetFollowUpKey\":null", ""));
        var r = OutputValidator.capture(root, voiceRequest()).get(0);
        assertThat(r.targetFollowUpKey()).isNull();
        assertThat(r.clarifications()).contains("FOLLOW_UP_NOT_FOUND");

        JsonNode ok = mapper.readTree(record("\"type\":\"COMPLETE_FOLLOW_UP\",\"targetFollowUpKey\":\"F1\"")
                .replace(",\"targetFollowUpKey\":null", ""));
        assertThat(OutputValidator.capture(ok, voiceRequest()).get(0).targetFollowUpKey()).isEqualTo("F1");
    }
}
