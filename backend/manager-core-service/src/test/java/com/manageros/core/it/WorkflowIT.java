package com.manageros.core.it;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class WorkflowIT extends IntegrationTestBase {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void idempotencyKeyReplaysTheSameResultAndRejectsDifferentBodies() throws Exception {
        Session s = register();
        Map<String, Object> body = Map.of("title", "Bütçe onayını takip et", "priority", "HIGH",
                "dueDate", LocalDate.now().plusDays(2).toString());
        JsonNode first = call(post("/api/v1/follow-ups", s, body).header("Idempotency-Key", "key-1"), 201);
        JsonNode second = call(post("/api/v1/follow-ups", s, body).header("Idempotency-Key", "key-1"), 201);
        assertThat(second.path("id").asString()).isEqualTo(first.path("id").asString());
        assertThat(jdbc.queryForObject("select count(*) from follow_ups where owner_id = ?", Integer.class, s.userId())).isEqualTo(1);

        JsonNode conflict = call(post("/api/v1/follow-ups", s, Map.of("title", "Başka", "priority", "NORMAL"))
                .header("Idempotency-Key", "key-1"), 409);
        assertThat(conflict.path("code").asString()).isEqualTo("idempotency-key-reused");
    }

    @Test
    void followUpLifecycleWithOptimisticLocking() throws Exception {
        Session s = register();
        JsonNode fu = call(post("/api/v1/follow-ups", s, Map.of("title", "Gecikmiş iş", "priority", "NORMAL",
                "dueDate", LocalDate.now().minusDays(1).toString())), 201);
        String id = fu.path("id").asString();
        assertThat(fu.path("overdue").asBoolean()).isTrue();
        assertThat(call(get("/api/v1/follow-ups?view=OVERDUE", s), 200).toString()).contains(id);

        JsonNode stale = call(post("/api/v1/follow-ups/" + id + "/complete", s, Map.of("version", 99)), 409);
        assertThat(stale.path("code").asString()).isNotBlank();

        JsonNode done = call(post("/api/v1/follow-ups/" + id + "/complete", s,
                Map.of("completionNotes", "Tamam", "version", fu.path("version").asLong())), 200);
        assertThat(done.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(done.path("overdue").asBoolean()).isFalse();
        assertThat(call(get("/api/v1/follow-ups?view=OVERDUE", s), 200).toString()).doesNotContain(id);

        JsonNode reopened = call(post("/api/v1/follow-ups/" + id + "/reopen", s, Map.of("version", done.path("version").asLong())), 200);
        assertThat(reopened.path("status").asString()).isEqualTo("OPEN");
    }

    @Test
    void agendaItemsCarryForwardToNextWeek() throws Exception {
        Session s = register();
        JsonNode categories = call(get("/api/v1/agenda/categories", s), 200);
        String categoryId = categories.get(0).path("id").asString();
        LocalDate lastWeek = LocalDate.now().minusDays(7);
        JsonNode item = call(post("/api/v1/agenda/items", s, Map.of("categoryId", categoryId, "title", "Kapasite riski",
                "priority", "CRITICAL", "status", "AT_RISK", "relevantDate", lastWeek.toString())), 201);
        JsonNode carried = call(post("/api/v1/agenda/carry-forward", s, Map.of("itemIds", List.of(item.path("id").asString()),
                "targetDate", LocalDate.now().toString())), 201);
        assertThat(carried.toString()).contains("Kapasite riski");
        JsonNode thisWeek = call(get("/api/v1/agenda/items?from=" + LocalDate.now().minusDays(1) + "&to=" + LocalDate.now().plusDays(1), s), 200);
        assertThat(thisWeek.toString()).contains("Kapasite riski");
    }

    @Test
    void reportsArePseudonymisedAndInvalidAiReferencesAreRejected() throws Exception {
        Session s = register();
        UUID member = createMember(s, "Selin", "Karaca");
        createObservation(s, member, "Selin müşteri sunumunu çok iyi yaptı", "POSITIVE");

        AI_RESPONSES.put("/internal/v1/reports/generate", """
                {"title":"1:1","sections":[{"key":"summary","heading":"Özet","content":"EMPLOYEE_A iyi bir sunum yaptı [O1] [O9]"}],
                 "references":["O1","O9"],"warnings":[],"clarificationQuestions":[],
                 "usage":{"provider":"deterministic","model":"rules","simulated":true},"promptVersion":"t@v1"}""");
        JsonNode rejected = call(post("/api/v1/reports/generate", s, Map.of("reportType", "ONE_TO_ONE_PREP",
                "teamMemberId", member, "language", "tr")), 502);
        assertThat(rejected.path("code").asString()).isEqualTo("ai-invalid-reference");

        String sent = AI_REQUESTS.stream().filter(r -> r.getPath().equals("/internal/v1/reports/generate"))
                .findFirst().orElseThrow().getBody().readUtf8();
        assertThat(sent).doesNotContain("Selin").doesNotContain("Karaca").contains("EMPLOYEE_A");

        AI_RESPONSES.put("/internal/v1/reports/generate", """
                {"title":"1:1","sections":[{"key":"summary","heading":"Özet","content":"EMPLOYEE_A iyi bir sunum yaptı [O1]"}],
                 "references":["O1"],"warnings":[],"clarificationQuestions":[],
                 "usage":{"provider":"deterministic","model":"rules","simulated":true},"promptVersion":"t@v1"}""");
        JsonNode report = call(post("/api/v1/reports/generate", s, Map.of("reportType", "ONE_TO_ONE_PREP",
                "teamMemberId", member, "language", "tr")), 201);
        assertThat(report.toString()).contains("Selin").doesNotContain("EMPLOYEE_A");
    }

    @Test
    void permanentMemberDeletionRequiresNameAndRemovesData() throws Exception {
        Session s = register();
        UUID member = createMember(s, "Kaan", "Öz");
        createObservation(s, member, "Kaan kod incelemesi yaptı", "POSITIVE");
        call(post("/api/v1/team-members/" + member + "/permanent-delete", s, Map.of("confirmName", "Yanlış İsim")), 400);
        call(post("/api/v1/team-members/" + member + "/permanent-delete", s, Map.of("confirmName", "Kaan Öz")), 204);
        call(get("/api/v1/team-members/" + member, s), 404);
        assertThat(jdbc.queryForObject("select count(*) from observations where team_member_id = ?", Integer.class, member)).isZero();
    }

    @Test
    void accountDeletionRequiresPasswordAndRemovesEverything() throws Exception {
        Session s = register();
        createMember(s, "Mert", "Ay");
        call(post("/api/v1/privacy/delete-account", s, Map.of("password", "Wrong-Password-9", "confirmation", "DELETE")), 400);
        mvc.perform(post("/api/v1/privacy/delete-account", s, Map.of("password", s.password(), "confirmation", "DELETE"))).andReturn();
        assertThat(jdbc.queryForObject("select count(*) from users where id = ?", Integer.class, s.userId())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from team_members where owner_id = ?", Integer.class, s.userId())).isZero();
        call(post("/api/v1/auth/login", null, Map.of("email", s.email(), "password", s.password())), 401);
    }

    @Test
    void privacyExportContainsOnlyOwnData() throws Exception {
        Session a = register();
        Session b = register();
        createMember(a, "Ada", "Bir");
        createMember(b, "Bora", "İki");
        String export = call(get("/api/v1/privacy/export", a), 200).toString();
        assertThat(export).contains("Ada").doesNotContain("Bora");
    }
}
