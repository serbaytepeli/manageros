package com.manageros.core.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Voice-first Smart Capture through the real core service and PostgreSQL. The AI service is a mock that returns
 * fixed structured output, so these tests check what the core does with it: employee resolution, follow-up
 * references, reminders, confirmation, duplicate protection and tenant isolation.
 */
class SmartCaptureIT extends IntegrationTestBase {

    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");
    private static final String EXTRACT = "/internal/v1/capture/extract";

    @Autowired
    JdbcTemplate jdbc;

    private static String record(String type, String alias, String title, LocalDate due, String extra) {
        return """
                {"type":"%s","sourceText":"s","title":"%s","description":null,"employeeAlias":%s,
                 "employeeMention":null,"sentiment":%s,"competencyKeys":[],"dueDate":%s,"dueDateText":null,
                 "dateAmbiguous":false,"priority":"NORMAL","projectReference":null,"impactCategories":[],
                 "agendaCategoryKey":null,"timeHorizon":null,"confidence":0.9,"clarifications":[]%s}"""
                .formatted(type, title, alias == null ? "null" : "\"" + alias + "\"",
                        "OBSERVATION".equals(type) ? "\"POSITIVE\"" : "null",
                        due == null ? "null" : "\"" + due + "\"", extra == null ? "" : "," + extra);
    }

    private static void aiReturns(String... records) {
        AI_RESPONSES.put(EXTRACT, "{\"records\":[" + String.join(",", records) + "],\"usage\":{\"provider\":\"deterministic\","
                + "\"model\":\"rules\",\"simulated\":true},\"promptVersion\":\"capture-extract@v2\"}");
    }

    private JsonNode lastExtractRequest() throws Exception {
        RecordedRequest r = AI_REQUESTS.stream().filter(x -> EXTRACT.equals(x.getPath())).reduce((a, b) -> b).orElseThrow();
        return mapper.readTree(r.getBody().clone().readString(StandardCharsets.UTF_8));
    }

    private JsonNode analyze(Session s, String text) throws Exception {
        return call(post("/api/v1/smart-capture/analyze", s, Map.of("text", text, "language", "tr")), 201);
    }

    @Test
    void primaryScenarioPreparesAndSavesAFollowUpWithOneConfirmation() throws Exception {
        Session s = register();
        UUID ahmet = createMember(s, "Ahmet", "Yılmaz");
        createMember(s, "Mehmet", "Kaya");
        LocalDate friday = LocalDate.now(ISTANBUL).plusDays(2);
        aiReturns(record("FOLLOW_UP", "EMPLOYEE_A", "İthalat işlemlerini tamamla", friday, null));

        JsonNode draft = analyze(s, "Ahmet'e ithalat işlemleriyle ilgili cumaya kadar bitirmesi gereken bir görev verdim.");

        // Names never leave the core service; open follow-ups are not sent for a plain new task.
        JsonNode sent = lastExtractRequest();
        assertThat(sent.path("text").asString()).doesNotContain("Ahmet").contains("EMPLOYEE_A");
        assertThat(sent.path("openFollowUps").size()).isZero();
        assertThat(sent.path("timeZone").asString()).isEqualTo("Europe/Istanbul");

        JsonNode p = draft.path("proposals").get(0);
        assertThat(p.path("type").asString()).isEqualTo("FOLLOW_UP");
        assertThat(p.path("teamMemberId").asString()).isEqualTo(ahmet.toString());
        assertThat(p.path("teamMemberName").asString()).isEqualTo("Ahmet Yılmaz");
        assertThat(p.path("dueDate").asString()).isEqualTo(friday.toString());
        assertThat(p.path("needsClarification").asBoolean()).isFalse();
        assertThat(p.path("reminderAt").isNull()).isTrue();

        Map<String, Object> confirm = Map.of("records", List.of(Map.of("type", "FOLLOW_UP", "proposalId", "p1",
                "followUp", Map.of("title", "İthalat işlemlerini tamamla", "teamMemberId", ahmet, "priority", "NORMAL",
                        "dueDate", friday.toString(), "recurrence", "NONE", "remindUntilCompleted", false))));
        String path = "/api/v1/smart-capture/drafts/" + draft.path("id").asString() + "/confirm";
        JsonNode first = call(post(path, s, confirm).header("Idempotency-Key", "confirm-1"), 200);
        // A retried request (same key, e.g. after a network timeout) replays the result instead of saving twice.
        JsonNode retry = call(post(path, s, confirm).header("Idempotency-Key", "confirm-1"), 200);
        assertThat(retry.path("created").get(0).path("id").asString()).isEqualTo(first.path("created").get(0).path("id").asString());
        // A second tap with a new key cannot confirm the same draft again.
        JsonNode again = call(post(path, s, confirm).header("Idempotency-Key", "confirm-2"), 409);
        assertThat(again.path("code").asString()).isEqualTo("draft-not-pending");
        assertThat(jdbc.queryForObject("select count(*) from follow_ups where owner_id = ?", Integer.class, s.userId())).isEqualTo(1);

        JsonNode counts = call(get("/api/v1/follow-ups/counts", s), 200);
        JsonNode upcoming = call(get("/api/v1/follow-ups?view=UPCOMING", s), 200);
        assertThat(upcoming.path("items").size()).isEqualTo(counts.path("upcoming").asInt()).isEqualTo(1);
    }

    @Test
    void explicitReminderBecomesAnInstantInTheManagersTimeZone() throws Exception {
        Session s = register();
        createMember(s, "Ahmet", "Yılmaz");
        LocalDate thursday = LocalDate.now(ISTANBUL).plusDays(1);
        aiReturns(record("FOLLOW_UP", "EMPLOYEE_A", "İthalat işlemlerini tamamla", thursday.plusDays(1),
                "\"reminderDate\":\"" + thursday + "\",\"reminderTime\":\"09:00\",\"reminderText\":\"perşembe sabahı saat dokuzda\""));
        JsonNode p = analyze(s, "Ahmet cuma günü ithalat işlemlerini tamamlasın, perşembe sabahı saat dokuzda bana hatırlat.")
                .path("proposals").get(0);
        Instant expected = LocalDateTime.of(thursday, java.time.LocalTime.of(9, 0)).atZone(ISTANBUL).toInstant();
        assertThat(Instant.parse(p.path("reminderAt").asString())).isEqualTo(expected);
        assertThat(p.path("needsClarification").asBoolean()).isFalse();
    }

    private static String reminderWithoutTime(LocalDate day) {
        return record("FOLLOW_UP", "EMPLOYEE_A", "Bu konuyu takip et", null,
                "\"reminderDate\":\"" + day + "\",\"reminderTime\":null,\"reminderText\":\"yarın hatırlat\"")
                .replace("\"clarifications\":[]", "\"clarifications\":[\"REMINDER_TIME_REQUIRED\"]");
    }

    private void setDefaultReminderTime(Session s, String time) throws Exception {
        JsonNode prefs = call(get("/api/v1/preferences", s), 200);
        Map<String, Object> body = mapper.convertValue(prefs, Map.class);
        body.put("defaultReminderTime", time);
        call(put("/api/v1/preferences", s, body), 200);
    }

    @Test
    void reminderWithoutTimeUsesTheManagersDefaultReminderTime() throws Exception {
        Session s = register();
        createMember(s, "Ayşe", "Demir");
        LocalDate tomorrow = LocalDate.now(ISTANBUL).plusDays(1);
        aiReturns(reminderWithoutTime(tomorrow));
        JsonNode p = analyze(s, "Ayşe'ye bu konuyu yarın hatırlat.").path("proposals").get(0);
        // 09:00 in the manager's time zone (the default), stated in the proposal so the app shows it before saving.
        assertThat(Instant.parse(p.path("reminderAt").asString()))
                .isEqualTo(LocalDateTime.of(tomorrow, java.time.LocalTime.of(9, 0)).atZone(ISTANBUL).toInstant());
        assertThat(p.path("clarifications").toString()).contains("REMINDER_DEFAULT_TIME").doesNotContain("REMINDER_TIME_REQUIRED");
        assertThat(p.path("needsClarification").asBoolean()).isFalse();
        assertThat(p.path("reminderDate").isNull()).isTrue();
    }

    @Test
    void theDefaultReminderTimeFollowsTheSetting() throws Exception {
        Session s = register();
        createMember(s, "Ayşe", "Demir");
        setDefaultReminderTime(s, "18:30:00");
        LocalDate tomorrow = LocalDate.now(ISTANBUL).plusDays(1);
        aiReturns(reminderWithoutTime(tomorrow));
        JsonNode p = analyze(s, "Ayşe'ye bu konuyu yarın hatırlat.").path("proposals").get(0);
        assertThat(Instant.parse(p.path("reminderAt").asString()))
                .isEqualTo(LocalDateTime.of(tomorrow, java.time.LocalTime.of(18, 30)).atZone(ISTANBUL).toInstant());
    }

    @Test
    void whenTheDefaultTimeHasPassedTheTimeIsAskedForInsteadOfDropped() throws Exception {
        Session s = register();
        createMember(s, "Ayşe", "Demir");
        setDefaultReminderTime(s, "00:00:00");
        LocalDate today = LocalDate.now(ISTANBUL);
        aiReturns(reminderWithoutTime(today));
        JsonNode p = analyze(s, "Ayşe'ye bu konuyu bugün hatırlat.").path("proposals").get(0);
        assertThat(p.path("reminderAt").isNull()).isTrue();
        assertThat(p.path("reminderDate").asString()).isEqualTo(today.toString());
        assertThat(p.path("clarifications").toString()).contains("REMINDER_TIME_REQUIRED");
        assertThat(p.path("needsClarification").asBoolean()).isTrue();
    }

    private JsonNode analyzeFor(Session s, UUID member, String text, int status) throws Exception {
        return call(post("/api/v1/smart-capture/analyze", s, Map.of("text", text, "language", "tr",
                "teamMemberId", member.toString())), status);
    }

    @Test
    void aTaskFromAMembersPageIsAssignedToThatMember() throws Exception {
        Session s = register();
        UUID ahmet = createMember(s, "Ahmet", "Yılmaz");
        UUID ayse = createMember(s, "Ayşe", "Demir");
        LocalDate friday = LocalDate.now(ISTANBUL).plusDays(3);
        aiReturns(
                // Names nobody, low confidence: becomes Ahmet's task and is pre-selected.
                record("FOLLOW_UP", null, "Raporu hazırla", friday, null).replace("\"confidence\":0.9", "\"confidence\":0.35"),
                // Unclear between task and observation: read as a task for Ahmet.
                record("OBSERVATION", null, "Raporlar", null, null)
                        .replace("\"confidence\":0.9,\"clarifications\":[]", "\"confidence\":0.45,\"clarifications\":[\"INTENT_UNCLEAR\"]"),
                // Names someone else: keeps that person.
                record("FOLLOW_UP", "EMPLOYEE_B", "Analizi gönder", null, null));
        JsonNode draft = analyzeFor(s, ahmet, "Raporu cumaya kadar hazırlasın. Raporlar. Ayşe analizi göndersin.", 201);
        JsonNode first = draft.path("proposals").get(0);
        assertThat(first.path("type").asString()).isEqualTo("FOLLOW_UP");
        assertThat(first.path("teamMemberId").asString()).isEqualTo(ahmet.toString());
        assertThat(first.path("teamMemberName").asString()).isEqualTo("Ahmet Yılmaz");
        assertThat(first.path("confidence").asDouble()).isGreaterThanOrEqualTo(0.75);
        assertThat(first.path("dueDate").asString()).isEqualTo(friday.toString());
        JsonNode second = draft.path("proposals").get(1);
        assertThat(second.path("type").asString()).isEqualTo("FOLLOW_UP");
        assertThat(second.path("teamMemberId").asString()).isEqualTo(ahmet.toString());
        assertThat(second.path("clarifications").toString()).doesNotContain("INTENT_UNCLEAR").doesNotContain("EMPLOYEE_REQUIRED");
        assertThat(second.path("needsClarification").asBoolean()).isFalse();
        JsonNode third = draft.path("proposals").get(2);
        assertThat(third.path("teamMemberId").asString()).isEqualTo(ayse.toString());
        // The AI only ever sees aliases, also in this mode.
        assertThat(lastExtractRequest().path("text").asString()).doesNotContain("Ahmet").doesNotContain("Ayşe");
    }

    @Test
    void aTaskCannotBeAssignedToAnotherManagersMember() throws Exception {
        Session other = register();
        UUID foreign = createMember(other, "Zeynep", "Arslan");
        Session s = register();
        createMember(s, "Ahmet", "Yılmaz");
        aiReturns(record("FOLLOW_UP", null, "Raporu hazırla", null, null));
        JsonNode problem = analyzeFor(s, foreign, "Raporu hazırlasın.", 404);
        assertThat(problem.path("code").asString()).isEqualTo("team-member-not-found");
        assertThat(jdbc.queryForObject("select count(*) from smart_capture_drafts where owner_id = ?", Integer.class, s.userId())).isZero();
    }

    @Test
    void unclearIntentIsPassedToTheManager() throws Exception {
        Session s = register();
        UUID ahmet = createMember(s, "Ahmet", "Yılmaz");
        aiReturns(record("OBSERVATION", "EMPLOYEE_A", "İthalat raporu", null, null)
                .replace("\"confidence\":0.9,\"clarifications\":[]", "\"confidence\":0.45,\"clarifications\":[\"INTENT_UNCLEAR\"]"));
        JsonNode draft = analyze(s, "Ahmet ithalat raporu.");
        JsonNode p = draft.path("proposals").get(0);
        assertThat(p.path("clarifications").toString()).contains("INTENT_UNCLEAR");
        assertThat(p.path("needsClarification").asBoolean()).isTrue();
        assertThat(p.path("teamMemberId").asString()).isEqualTo(ahmet.toString());
        // Nothing is saved until the manager confirms; the manager may confirm it as a follow-up instead.
        assertThat(jdbc.queryForObject("select count(*) from observations where owner_id = ?", Integer.class, s.userId())).isZero();
        Map<String, Object> confirm = Map.of("records", List.of(Map.of("type", "FOLLOW_UP", "proposalId", "p1",
                "followUp", Map.of("title", "İthalat raporu", "teamMemberId", ahmet, "priority", "NORMAL",
                        "recurrence", "NONE", "remindUntilCompleted", false))));
        call(post("/api/v1/smart-capture/drafts/" + draft.path("id").asString() + "/confirm", s, confirm)
                .header("Idempotency-Key", "intent-1"), 200);
        assertThat(jdbc.queryForObject("select count(*) from follow_ups where owner_id = ?", Integer.class, s.userId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from observations where owner_id = ?", Integer.class, s.userId())).isZero();
    }

    @Test
    void reminderInThePastIsFlaggedNotSaved() throws Exception {
        Session s = register();
        LocalDate yesterday = LocalDate.now(ISTANBUL).minusDays(1);
        aiReturns(record("FOLLOW_UP", null, "Raporu gönder", LocalDate.now(ISTANBUL).plusDays(3),
                "\"reminderDate\":\"" + yesterday + "\",\"reminderTime\":\"09:00\",\"reminderText\":\"dün saat 9\""));
        JsonNode p = analyze(s, "Raporu gönder, dün saat 9'da hatırlat.").path("proposals").get(0);
        assertThat(p.path("reminderAt").isNull()).isTrue();
        assertThat(p.path("clarifications").toString()).contains("REMINDER_IN_PAST");
    }

    @Test
    void ambiguousAndUnknownEmployeesAreNeverAssigned() throws Exception {
        Session s = register();
        createMember(s, "Ayşe", "Demir");
        createMember(s, "Ayşe", "Kara");
        aiReturns(record("FOLLOW_UP", null, "Analizi tamamla", null, null));
        JsonNode p = analyze(s, "Ayşe'ye analizi tamamlamasını söyledim.").path("proposals").get(0);
        assertThat(lastExtractRequest().path("text").asString()).contains("AMBIGUOUS_PERSON_1").doesNotContain("Ayşe");
        // The mock's sourceText is plain, so the core finds the ambiguity token in the pseudonymised request.
        assertThat(p.path("teamMemberId").isNull()).isTrue();

        aiReturns("""
                {"type":"FOLLOW_UP","sourceText":"AMBIGUOUS_PERSON_1 analizi","title":"Analizi tamamla","description":null,
                 "employeeAlias":null,"employeeMention":null,"sentiment":null,"competencyKeys":[],"dueDate":null,
                 "dueDateText":null,"dateAmbiguous":false,"priority":"NORMAL","projectReference":null,"impactCategories":[],
                 "agendaCategoryKey":null,"timeHorizon":null,"confidence":0.9,"clarifications":[]}""");
        JsonNode ambiguous = analyze(s, "Ayşe'ye analizi tamamlamasını söyledim.").path("proposals").get(0);
        assertThat(ambiguous.path("candidateMembers").size()).isEqualTo(2);
        assertThat(ambiguous.path("clarifications").toString()).contains("AMBIGUOUS_EMPLOYEE");

        aiReturns("""
                {"type":"FOLLOW_UP","sourceText":"s","title":"Raporu hazırla","description":null,"employeeAlias":"EMPLOYEE_Z",
                 "employeeMention":"Zeynep","sentiment":null,"competencyKeys":[],"dueDate":null,"dueDateText":null,
                 "dateAmbiguous":false,"priority":"NORMAL","projectReference":null,"impactCategories":[],
                 "agendaCategoryKey":null,"timeHorizon":null,"confidence":0.9,"clarifications":[]}""");
        JsonNode unknown = analyze(s, "Zeynep'e raporu hazırlamasını söyledim.").path("proposals").get(0);
        assertThat(unknown.path("teamMemberId").isNull()).isTrue();
        assertThat(unknown.path("unresolvedMention").asString()).isEqualTo("Zeynep");
        assertThat(unknown.path("clarifications").toString()).contains("UNKNOWN_EMPLOYEE");
    }

    private UUID createFollowUp(Session s, String title, UUID member, LocalDate due, Instant reminderAt) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>(Map.of("title", title, "priority", "NORMAL"));
        if (member != null) {
            body.put("teamMemberId", member);
        }
        if (due != null) {
            body.put("dueDate", due.toString());
        }
        if (reminderAt != null) {
            body.put("reminderAt", reminderAt.toString());
        }
        return UUID.fromString(call(post("/api/v1/follow-ups", s, body), 201).path("id").asString());
    }

    @Test
    void completesAnExistingFollowUpAfterConfirmation() throws Exception {
        Session s = register();
        UUID target = createFollowUp(s, "Lisans yenileme onayı", null, LocalDate.now(ISTANBUL).plusDays(5), null);
        createFollowUp(s, "Sprint retrosu", null, null, null);
        aiReturns(record("COMPLETE_FOLLOW_UP", null, "Lisans yenileme onayı tamamlandı", null, "\"targetFollowUpKey\":\"F1\""));

        JsonNode draft = analyze(s, "Lisans yenileme onayı tamamlandı.");
        JsonNode sent = lastExtractRequest().path("openFollowUps");
        assertThat(sent.size()).isEqualTo(2);
        String keyOfTarget = null;
        for (JsonNode ref : sent) {
            if ("Lisans yenileme onayı".equals(ref.path("title").asString())) {
                keyOfTarget = ref.path("key").asString();
            }
        }
        assertThat(keyOfTarget).isNotNull();
        aiReturns(record("COMPLETE_FOLLOW_UP", null, "Lisans yenileme onayı tamamlandı", null,
                "\"targetFollowUpKey\":\"" + keyOfTarget + "\""));
        draft = analyze(s, "Lisans yenileme onayı tamamlandı.");
        JsonNode p = draft.path("proposals").get(0);
        assertThat(p.path("type").asString()).isEqualTo("COMPLETE_FOLLOW_UP");
        assertThat(p.path("targetFollowUp").path("id").asString()).isEqualTo(target.toString());
        assertThat(p.path("needsClarification").asBoolean()).isFalse();

        call(post("/api/v1/smart-capture/drafts/" + draft.path("id").asString() + "/confirm", s,
                Map.of("records", List.of(Map.of("type", "COMPLETE_FOLLOW_UP", "proposalId", "p1",
                        "followUpAction", Map.of("followUpId", target))))), 200);
        assertThat(call(get("/api/v1/follow-ups/" + target, s), 200).path("followUp").path("status").asString())
                .isEqualTo("COMPLETED");
    }

    @Test
    void unknownFollowUpKeyIsReportedInsteadOfGuessed() throws Exception {
        Session s = register();
        createFollowUp(s, "Lisans yenileme onayı", null, null, null);
        aiReturns(record("COMPLETE_FOLLOW_UP", null, "x", null, "\"targetFollowUpKey\":\"F42\""));
        JsonNode p = analyze(s, "Bütçe onayı tamamlandı.").path("proposals").get(0);
        assertThat(p.path("targetFollowUp").isNull()).isTrue();
        assertThat(p.path("clarifications").toString()).contains("FOLLOW_UP_NOT_FOUND");
    }

    @Test
    void reschedulingKeepsTheExistingReminderUnlessANewOneIsGiven() throws Exception {
        Session s = register();
        UUID ahmet = createMember(s, "Ahmet", "Yılmaz");
        Instant reminder = Instant.now().plusSeconds(86_400).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        UUID target = createFollowUp(s, "İthalat işlemlerini tamamla", ahmet, LocalDate.now(ISTANBUL).plusDays(2), reminder);
        LocalDate monday = LocalDate.now(ISTANBUL).plusDays(5);
        aiReturns(record("RESCHEDULE_FOLLOW_UP", "EMPLOYEE_A", "x", monday, "\"targetFollowUpKey\":\"F1\""));
        JsonNode draft = analyze(s, "Ahmet'in ithalat işlemleri görevini pazartesiye ötele.");
        JsonNode ref = lastExtractRequest().path("openFollowUps").get(0);
        assertThat(ref.path("employeeAlias").asString()).isEqualTo("EMPLOYEE_A");
        JsonNode p = draft.path("proposals").get(0);
        assertThat(p.path("targetFollowUp").path("id").asString()).isEqualTo(target.toString());
        assertThat(p.path("dueDate").asString()).isEqualTo(monday.toString());

        call(post("/api/v1/smart-capture/drafts/" + draft.path("id").asString() + "/confirm", s,
                Map.of("records", List.of(Map.of("type", "RESCHEDULE_FOLLOW_UP", "proposalId", "p1",
                        "followUpAction", Map.of("followUpId", target, "dueDate", monday.toString()))))), 200);
        JsonNode updated = call(get("/api/v1/follow-ups/" + target, s), 200).path("followUp");
        assertThat(updated.path("dueDate").asString()).isEqualTo(monday.toString());
        assertThat(Instant.parse(updated.path("reminderAt").asString())).isEqualTo(reminder);
    }

    @Test
    void aManagerCannotCompleteOrRescheduleAnotherManagersFollowUp() throws Exception {
        Session alice = register();
        Session bob = register();
        UUID alicesTask = createFollowUp(alice, "Lisans yenileme onayı", null, LocalDate.now(ISTANBUL).plusDays(3), null);

        aiReturns(record("COMPLETE_FOLLOW_UP", null, "Lisans yenileme onayı tamamlandı", null, "\"targetFollowUpKey\":\"F1\""));
        JsonNode bobsDraft = analyze(bob, "Lisans yenileme onayı tamamlandı.");
        // Bob has no open follow-ups: nothing of Alice's is offered to the AI and no target is proposed.
        assertThat(lastExtractRequest().path("openFollowUps").size()).isZero();
        assertThat(bobsDraft.path("proposals").get(0).path("targetFollowUp").isNull()).isTrue();

        String path = "/api/v1/smart-capture/drafts/" + bobsDraft.path("id").asString() + "/confirm";
        call(post(path, bob, Map.of("records", List.of(Map.of("type", "COMPLETE_FOLLOW_UP",
                "followUpAction", Map.of("followUpId", alicesTask))))), 404);
        call(post(path, bob, Map.of("records", List.of(Map.of("type", "RESCHEDULE_FOLLOW_UP",
                "followUpAction", Map.of("followUpId", alicesTask, "dueDate", LocalDate.now(ISTANBUL).plusDays(9).toString()))))), 404);
        JsonNode untouched = call(get("/api/v1/follow-ups/" + alicesTask, alice), 200).path("followUp");
        assertThat(untouched.path("status").asString()).isEqualTo("OPEN");
        assertThat(untouched.path("dueDate").asString()).isEqualTo(LocalDate.now(ISTANBUL).plusDays(3).toString());

        // Bob cannot read or confirm Alice's drafts either.
        aiReturns(record("FOLLOW_UP", null, "Gizli görev", null, null));
        JsonNode alicesDraft = analyze(alice, "Gizli görev");
        call(get("/api/v1/smart-capture/drafts/" + alicesDraft.path("id").asString(), bob), 404);
    }

    @Test
    void multipleRecordsAreConfirmedTogether() throws Exception {
        Session s = register();
        UUID ahmet = createMember(s, "Ahmet", "Yılmaz");
        UUID mehmet = createMember(s, "Mehmet", "Kaya");
        LocalDate friday = LocalDate.now(ISTANBUL).plusDays(2);
        aiReturns(record("FOLLOW_UP", "EMPLOYEE_A", "İthalat işlemlerini tamamla", friday, null),
                record("OBSERVATION", "EMPLOYEE_B", "Toplantıda çok iyi performans gösterdi", null, null));
        JsonNode draft = analyze(s, "Ahmet cuma gününe kadar ithalat işlemlerini tamamlasın. Mehmet bugün toplantıda çok iyi performans gösterdi.");
        assertThat(draft.path("proposals").size()).isEqualTo(2);
        assertThat(draft.path("proposals").get(1).path("teamMemberId").asString()).isEqualTo(mehmet.toString());

        JsonNode result = call(post("/api/v1/smart-capture/drafts/" + draft.path("id").asString() + "/confirm", s,
                Map.of("records", List.of(
                        Map.of("type", "FOLLOW_UP", "proposalId", "p1", "followUp", Map.of("title", "İthalat işlemlerini tamamla",
                                "teamMemberId", ahmet, "priority", "NORMAL", "dueDate", friday.toString(), "remindUntilCompleted", false)),
                        Map.of("type", "OBSERVATION", "proposalId", "p2", "observation", Map.of("teamMemberId", mehmet,
                                "observedOn", LocalDate.now(ISTANBUL).toString(), "title", "Toplantıda çok iyi performans gösterdi",
                                "originalText", "Mehmet bugün toplantıda çok iyi performans gösterdi.", "sentiment", "POSITIVE"))))), 200);
        assertThat(result.path("created").size()).isEqualTo(2);
    }

    @Test
    void discardedDraftCannotBeConfirmed() throws Exception {
        Session s = register();
        aiReturns(record("FOLLOW_UP", null, "Raporu gönder", null, null));
        JsonNode draft = analyze(s, "Raporu gönder");
        String id = draft.path("id").asString();
        call(post("/api/v1/smart-capture/drafts/" + id + "/discard", s, Map.of()), 200);
        call(post("/api/v1/smart-capture/drafts/" + id + "/confirm", s, Map.of("records", List.of(Map.of("type", "FOLLOW_UP",
                "followUp", Map.of("title", "Raporu gönder", "priority", "NORMAL", "remindUntilCompleted", false))))), 409);
        assertThat(jdbc.queryForObject("select count(*) from follow_ups where owner_id = ?", Integer.class, s.userId())).isZero();
    }
}
