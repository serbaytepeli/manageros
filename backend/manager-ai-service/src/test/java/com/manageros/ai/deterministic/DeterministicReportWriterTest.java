package com.manageros.ai.deterministic;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manageros.ai.api.Contracts;
import com.manageros.ai.llm.OutputValidator;
import com.manageros.ai.provider.ReportBlueprints;
import java.io.IOException;
import java.io.InputStream;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class DeterministicReportWriterTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern REF = Pattern.compile("\\[([A-Z]\\d+)]");

    static JsonNode context(String name) throws IOException {
        try (InputStream in = DeterministicReportWriterTest.class.getResourceAsStream("/contexts/" + name + ".json")) {
            return MAPPER.readTree(in);
        }
    }

    static Stream<Arguments> cases() {
        Stream.Builder<Arguments> b = Stream.builder();
        for (String lang : new String[]{"tr", "en"}) {
            for (String t : new String[]{"ONE_TO_ONE_PREP", "ANNUAL_REVIEW", "MID_YEAR_REVIEW", "DEVELOPMENT_CONVERSATION",
                    "CRITICAL_FEEDBACK", "OBSERVATION_SUMMARY"}) {
                b.add(Arguments.of(t, null, "employee", lang));
            }
            b.add(Arguments.of("WEEKLY_EXECUTIVE", null, "weekly", lang));
            for (String f : ReportBlueprints.ACHIEVEMENT_FORMATS) {
                b.add(Arguments.of("ACHIEVEMENT_NARRATIVE", f, "achievement", lang));
            }
            b.add(Arguments.of("SELF_PERFORMANCE", null, "self", lang));
            for (String m : ReportBlueprints.STRATEGY_MODES) {
                b.add(Arguments.of("STRATEGY_ANALYSIS", m, "strategy", lang));
            }
        }
        return b.build();
    }

    @ParameterizedTest(name = "{0} {1} {3}")
    @MethodSource("cases")
    void producesBlueprintSectionsWithValidCitations(String type, String variant, String ctxName, String lang) throws IOException {
        JsonNode ctx = context(ctxName);
        Contracts.ReportRequest request = new Contracts.ReportRequest(type, variant, lang, "BALANCED_CONSTRUCTIVE", null, null, null, ctx);
        Contracts.ReportResponse response = DeterministicReportWriter.write(request);

        var expectedKeys = ReportBlueprints.sections(type, variant, ctx).stream().map(ReportBlueprints.SectionSpec::key).toList();
        assertThat(response.sections()).extracting(Contracts.Section::key).containsExactlyElementsOf(expectedKeys);
        assertThat(response.title()).isNotBlank();
        Set<String> known = OutputValidator.knownRefs(ctx);
        for (Contracts.Section s : response.sections()) {
            assertThat(s.heading()).isNotBlank();
            assertThat(s.content()).isNotBlank().doesNotContain("null").doesNotContain("[X9]");
            Matcher m = REF.matcher(s.content());
            while (m.find()) {
                assertThat(known).contains(m.group(1));
                assertThat(response.references()).contains(m.group(1));
            }
        }
        assertThat(known).containsAll(response.references());
    }

    @Test
    void employeeReportNeverContainsRatings() throws IOException {
        var response = DeterministicReportWriter.write(new Contracts.ReportRequest("ANNUAL_REVIEW", null, "en", null, null, null, null,
                context("employee")));
        String all = String.join("\n", response.sections().stream().map(Contracts.Section::content).toList()).toLowerCase();
        assertThat(all).doesNotContain("score").doesNotContain("/10").doesNotContain("rating:").doesNotContain("rank ");
        assertThat(all).contains("no rating, ranking or employment decision");
    }

    @Test
    void achievementMissingInformationBecomesClarifications() throws IOException {
        var response = DeterministicReportWriter.write(new Contracts.ReportRequest("ACHIEVEMENT_NARRATIVE", "EMAIL_DRAFT", "tr", null,
                null, null, null, context("achievement")));
        assertThat(response.clarificationQuestions()).hasSize(2);
        assertThat(response.sections().get(0).content()).contains("Merhaba").contains("[A1]");
    }

    @Test
    void weeklyReportFlagsItemsNeedingAttention() throws IOException {
        var response = DeterministicReportWriter.write(new Contracts.ReportRequest("WEEKLY_EXECUTIVE", null, "tr", null, null, null,
                null, context("weekly")));
        var attention = response.sections().stream().filter(s -> s.key().equals("attention_needed")).findFirst().orElseThrow();
        assertThat(attention.content()).contains("[G1]").contains("kritik").doesNotContain("[G2]");
    }
}
