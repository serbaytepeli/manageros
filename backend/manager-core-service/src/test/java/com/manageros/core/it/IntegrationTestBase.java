package com.manageros.core.it;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Boots the full core service against a real PostgreSQL 16 (Testcontainers) and a mock AI service. The mock
 * records every request so tests can assert what data left the core service.
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
public abstract class IntegrationTestBase {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    static final MockWebServer AI = new MockWebServer();
    static final Map<String, String> AI_RESPONSES = new ConcurrentHashMap<>();
    static final List<RecordedRequest> AI_REQUESTS = new CopyOnWriteArrayList<>();
    static final Map<String, Integer> AI_STATUS = new ConcurrentHashMap<>();

    static {
        POSTGRES.start();
        AI.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                AI_REQUESTS.add(request);
                if (request.getHeader("X-ManagerOS-Signature") == null) {
                    return new MockResponse().setResponseCode(401);
                }
                String body = AI_RESPONSES.get(request.getPath());
                if (body == null) {
                    return new MockResponse().setResponseCode(503);
                }
                return new MockResponse().setResponseCode(AI_STATUS.getOrDefault(request.getPath(), 200))
                        .setHeader("Content-Type", "application/json").setBody(body);
            }
        });
        try {
            AI.start();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("manageros.ai.service-url", () -> AI.url("/").toString().replaceAll("/$", ""));
        registry.add("manageros.ai.max-retries", () -> "0");
    }

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper mapper;

    @BeforeEach
    void resetAi() {
        AI_REQUESTS.clear();
        AI_RESPONSES.clear();
        AI_STATUS.clear();
        AI_RESPONSES.put("/internal/v1/info", """
                {"provider":"deterministic","model":"rules","simulated":true,"external":false,"processingDestination":"local",
                 "speechProvider":"none","speechAvailable":false,"speechExternal":false,"speechSimulated":false}""");
    }

    protected record Session(String accessToken, String refreshToken, UUID userId, String email, String password) {
    }

    protected Session register() throws Exception {
        String email = "it-" + UUID.randomUUID() + "@example.test";
        String password = "Correct-Horse-42";
        JsonNode r = json(mvc.perform(post("/api/v1/auth/register", null, Map.of("email", email, "password", password,
                "displayName", "Test Manager", "language", "tr", "deviceName", "it"))).andReturn(), 201);
        return new Session(r.path("accessToken").asString(), r.path("refreshToken").asString(),
                UUID.fromString(r.path("user").path("id").asString()), email, password);
    }

    protected MockHttpServletRequestBuilder post(String path, Session s, Object body) throws Exception {
        MockHttpServletRequestBuilder b = MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(body));
        return s == null ? b : b.header("Authorization", "Bearer " + s.accessToken());
    }

    protected MockHttpServletRequestBuilder put(String path, Session s, Object body) throws Exception {
        return MockMvcRequestBuilders.put(path).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(body)).header("Authorization", "Bearer " + s.accessToken());
    }

    protected MockHttpServletRequestBuilder get(String path, Session s) {
        return MockMvcRequestBuilders.get(path).header("Authorization", "Bearer " + s.accessToken());
    }

    protected JsonNode json(MvcResult result, int expectedStatus) throws Exception {
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        if (result.getResponse().getStatus() != expectedStatus) {
            throw new AssertionError("Expected HTTP " + expectedStatus + " but got " + result.getResponse().getStatus() + ": " + body);
        }
        return body.isEmpty() ? mapper.nullNode() : mapper.readTree(body);
    }

    protected JsonNode call(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        return json(mvc.perform(request).andReturn(), expectedStatus);
    }

    protected UUID createMember(Session s, String first, String last) throws Exception {
        JsonNode r = call(post("/api/v1/team-members", s, Map.of("firstName", first, "lastName", last,
                "role", "SOFTWARE_DEVELOPER", "seniority", "SENIOR")), 201);
        return UUID.fromString(r.path("id").asString());
    }

    protected UUID createObservation(Session s, UUID member, String title, String sentiment) throws Exception {
        JsonNode r = call(post("/api/v1/observations", s, Map.of("teamMemberId", member,
                "observedOn", java.time.LocalDate.now().minusDays(3).toString(), "title", title,
                "originalText", title + " — ayrıntı", "sentiment", sentiment)), 201);
        return UUID.fromString(r.path("id").asString());
    }
}
