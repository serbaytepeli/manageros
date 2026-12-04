package com.manageros.core.it;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class AuthAndIsolationIT extends IntegrationTestBase {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void flywayMigrationsAreApplied() {
        Integer applied = jdbc.queryForObject("select count(*) from flyway_schema_history where success", Integer.class);
        assertThat(applied).isGreaterThanOrEqualTo(1);
    }

    @Test
    void loginFailuresAreGeneric() throws Exception {
        Session s = register();
        JsonNode wrongPassword = call(post("/api/v1/auth/login", null, Map.of("email", s.email(), "password", "Wrong-Password-1")), 401);
        JsonNode unknownUser = call(post("/api/v1/auth/login", null, Map.of("email", "nobody@example.test", "password", "Wrong-Password-1")), 401);
        assertThat(wrongPassword.path("detail").asString()).isEqualTo(unknownUser.path("detail").asString());
    }

    @Test
    void refreshTokensRotateAndReuseRevokesTheSession() throws Exception {
        Session s = register();
        JsonNode first = call(post("/api/v1/auth/refresh", null, Map.of("refreshToken", s.refreshToken())), 200);
        String rotated = first.path("refreshToken").asString();
        assertThat(rotated).isNotEqualTo(s.refreshToken());

        // Replaying the old token is treated as theft: rejected, and the whole session is revoked.
        call(post("/api/v1/auth/refresh", null, Map.of("refreshToken", s.refreshToken())), 401);
        call(post("/api/v1/auth/refresh", null, Map.of("refreshToken", rotated)), 401);
        call(get("/api/v1/team-members", new Session(first.path("accessToken").asString(), null, null, null, null)), 401);
    }

    @Test
    void logoutInvalidatesAccessTokenImmediately() throws Exception {
        Session s = register();
        call(get("/api/v1/team-members", s), 200);
        mvc.perform(post("/api/v1/auth/logout", s, Map.of())).andReturn();
        call(get("/api/v1/team-members", s), 401);
    }

    @Test
    void usersCannotSeeOrReferenceEachOthersData() throws Exception {
        Session alice = register();
        Session bob = register();
        UUID member = createMember(alice, "Deniz", "Arslan");
        UUID obs = createObservation(alice, member, "Gizli gözlem", "POSITIVE");

        call(get("/api/v1/team-members/" + member, bob), 404);
        call(get("/api/v1/observations/" + obs, bob), 404);
        assertThat(call(get("/api/v1/team-members", bob), 200)).isEmpty();
        assertThat(call(get("/api/v1/observations", bob), 200).toString()).doesNotContain("Gizli");

        // Bob cannot attach his own records to Alice's team member.
        mvc.perform(post("/api/v1/observations", bob, Map.of("teamMemberId", member, "observedOn", "2026-01-01",
                "title", "x", "originalText", "x", "sentiment", "NEUTRAL"))).andReturn();
        assertThat(jdbc.queryForObject("select count(*) from observations where owner_id = ?", Integer.class, bob.userId())).isZero();
    }

    @Test
    void sensitiveColumnsAreEncryptedAtRest() throws Exception {
        Session s = register();
        UUID member = createMember(s, "Ece", "Tuna");
        call(put("/api/v1/team-members/" + member, s, Map.of("firstName", "Ece", "lastName", "Tuna",
                "role", "SOFTWARE_DEVELOPER", "seniority", "SENIOR", "profileNotes", "Özel profil notu", "version", 0)), 200);
        createObservation(s, member, "Çok hassas bir not", "NEGATIVE");
        String stored = jdbc.queryForObject("select title_enc from observations where owner_id = ?", String.class, s.userId());
        assertThat(stored).startsWith("enc:v1:").doesNotContain("hassas");
        String notes = jdbc.queryForObject("select profile_notes_enc from team_members where id = ?", String.class, member);
        assertThat(notes).startsWith("enc:v1:").doesNotContain("profil");
    }
}
