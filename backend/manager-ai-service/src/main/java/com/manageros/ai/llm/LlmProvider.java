package com.manageros.ai.llm;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import com.manageros.ai.api.Contracts;
import com.manageros.ai.error.AiServiceException;
import com.manageros.ai.prompt.PromptLibrary;
import com.manageros.ai.provider.AiProvider;
import com.manageros.ai.provider.Pricing;
import com.manageros.ai.provider.ReportBlueprints;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Provider backed by an external language model. Inputs are already pseudonymised by the core service; this
 * class wraps them in a JSON envelope, requests schema-constrained output and validates the result. Prompt and
 * output content is never logged.
 */
public class LlmProvider implements AiProvider {

    private static final Logger log = LoggerFactory.getLogger(LlmProvider.class);

    private final ModelClient client;
    private final PromptLibrary prompts;
    private final ObjectMapper mapper;

    public LlmProvider(ModelClient client, PromptLibrary prompts, ObjectMapper mapper) {
        this.client = client;
        this.prompts = prompts;
        this.mapper = mapper;
    }

    @Override
    public String name() {
        return client.provider();
    }

    @Override
    public String model() {
        return client.model();
    }

    @Override
    public boolean simulated() {
        return false;
    }

    @Override
    public boolean external() {
        return true;
    }

    @Override
    public String processingDestination() {
        return client.processingDestination();
    }

    @Override
    public Contracts.CaptureResponse extract(Contracts.CaptureRequest request) {
        ObjectNode input = mapper.createObjectNode();
        input.put("language", request.lang());
        input.put("today", request.today().toString());
        input.put("timeZone", request.timeZone());
        input.set("team", mapper.valueToTree(request.teamOrEmpty()));
        input.set("competencies", mapper.valueToTree(request.competenciesOrEmpty()));
        input.set("agendaCategories", mapper.valueToTree(request.categoriesOrEmpty()));
        input.set("openFollowUps", mapper.valueToTree(request.followUpsOrEmpty()));
        input.put("text", request.text());
        long start = System.nanoTime();
        ModelClient.Result result = client.completeJson(prompts.capture().text(), write(input), "capture_records", OutputSchemas.capture());
        var records = OutputValidator.capture(parse(result.json()), request);
        return new Contracts.CaptureResponse(records, usage(result, start), prompts.capture().id());
    }

    @Override
    public Contracts.ReportResponse generate(Contracts.ReportRequest request) {
        ObjectNode input = mapper.createObjectNode();
        input.put("reportType", request.reportType());
        input.put("variant", request.variant());
        input.put("language", request.lang());
        input.put("tone", request.tone() == null ? "BALANCED_CONSTRUCTIVE" : request.tone());
        ObjectNode period = input.putObject("period");
        period.put("start", request.periodStart() == null ? null : request.periodStart().toString());
        period.put("end", request.periodEnd() == null ? null : request.periodEnd().toString());
        ArrayNode required = input.putArray("requiredSections");
        for (ReportBlueprints.SectionSpec s : ReportBlueprints.sections(request.reportType(), request.variant(), request.context())) {
            ObjectNode n = required.addObject();
            n.put("key", s.key());
            n.put("heading", s.heading(request.lang()));
            n.put("purpose", s.purpose());
        }
        input.put("managerInstructions", request.instructions());
        input.set("context", request.context());
        long start = System.nanoTime();
        ModelClient.Result result = client.completeJson(prompts.report().text(), write(input), "report", OutputSchemas.report());
        Contracts.ReportResponse validated = OutputValidator.report(parse(result.json()), request);
        return new Contracts.ReportResponse(validated.title(), validated.sections(), validated.references(),
                validated.warnings(), validated.clarificationQuestions(), usage(result, start), prompts.report().id());
    }

    @Override
    public Contracts.RefineResponse refine(Contracts.RefineRequest request) {
        ObjectNode input = mapper.createObjectNode();
        input.put("instruction", request.instruction());
        input.put("language", request.lang());
        input.put("text", request.text());
        long start = System.nanoTime();
        ModelClient.Result result = client.completeJson(prompts.refine().text(), write(input), "refined_text", OutputSchemas.refine());
        return new Contracts.RefineResponse(OutputValidator.refine(parse(result.json())), usage(result, start), prompts.refine().id());
    }

    private Contracts.Usage usage(ModelClient.Result result, long startNanos) {
        long latency = (System.nanoTime() - startNanos) / 1_000_000;
        log.info("AI call completed: provider={} model={} inputTokens={} outputTokens={} latencyMs={}",
                client.provider(), client.model(), result.inputTokens(), result.outputTokens(), latency);
        return new Contracts.Usage(client.provider(), client.model(), result.inputTokens(), result.outputTokens(), latency,
                false, client.billedPerToken() ? Pricing.estimate(client.model(), result.inputTokens(), result.outputTokens()) : null);
    }

    private String write(JsonNode node) {
        try {
            return mapper.writeValueAsString(node);
        } catch (JacksonException e) {
            throw new IllegalStateException(e);
        }
    }

    private JsonNode parse(String json) {
        try {
            JsonNode node = mapper.readTree(json);
            if (node == null || !node.isObject()) {
                throw AiServiceException.invalidOutput("Model output was not a JSON object");
            }
            return node;
        } catch (JacksonException e) {
            throw AiServiceException.invalidOutput("Model output was not valid JSON");
        }
    }
}
