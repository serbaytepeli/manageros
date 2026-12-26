package com.manageros.ai.llm;

import com.manageros.ai.error.AiServiceException;
import java.util.Iterator;
import org.springframework.http.HttpStatus;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Consumes a Responses API server-sent-event stream. Output counts only after {@code response.completed};
 * {@code response.failed}, {@code response.incomplete}, {@code error} events and streams that end early are
 * failures. Event contents are never logged.
 */
public final class ResponsesStreamParser {

    /** Text of the completed response plus usage, and the error param when a capability was rejected. */
    public record Outcome(String text, Integer inputTokens, Integer outputTokens) {
    }

    private final ObjectMapper mapper;
    private final String requestId;
    private final StringBuilder text = new StringBuilder();
    private final StringBuilder data = new StringBuilder();
    private boolean refused;
    private Outcome outcome;

    public ResponsesStreamParser(ObjectMapper mapper, String requestId) {
        this.mapper = mapper;
        this.requestId = requestId;
    }

    public Outcome parse(Iterator<String> lines) {
        while (lines.hasNext() && outcome == null) {
            String line = lines.next();
            if (line.isEmpty()) {
                dispatch();
            } else if (line.startsWith("data:")) {
                if (!data.isEmpty()) {
                    data.append('\n');
                }
                data.append(line.substring(5).stripLeading());
            }
            // "event:", "id:", "retry:" and ":" comment lines carry nothing we need: the JSON has a "type".
        }
        if (outcome == null) {
            dispatch();
        }
        if (outcome == null) {
            throw new AiServiceException(HttpStatus.BAD_GATEWAY, SubscriptionErrors.INTERRUPTED,
                    "The ChatGPT response ended before it completed; try again");
        }
        return outcome;
    }

    private void dispatch() {
        if (data.isEmpty()) {
            return;
        }
        String payload = data.toString();
        data.setLength(0);
        if ("[DONE]".equals(payload)) {
            return;
        }
        JsonNode event;
        try {
            event = mapper.readTree(payload);
        } catch (JacksonException e) {
            throw AiServiceException.invalidOutput("The ChatGPT stream contained an unreadable event");
        }
        switch (event.path("type").asString("")) {
            case "response.output_text.delta" -> text.append(event.path("delta").asString(""));
            case "response.refusal.delta", "response.refusal.done" -> refused = true;
            case "response.completed" -> complete(event.path("response"));
            case "response.failed" -> {
                JsonNode error = event.path("response").path("error");
                throw SubscriptionErrors.map(0, error.path("code").asString(null), requestId);
            }
            case "response.incomplete" -> throw AiServiceException.invalidOutput(
                    "The ChatGPT response was incomplete (" + event.path("response").path("incomplete_details")
                            .path("reason").asString("unknown") + ")");
            case "error" -> {
                JsonNode error = event.has("error") ? event.path("error") : event;
                throw SubscriptionErrors.map(0, error.path("code").asString(null), requestId);
            }
            default -> {
                // created / in_progress / output_item.* / content_part.* and other progress events
            }
        }
    }

    private void complete(JsonNode response) {
        if (refused) {
            throw new AiServiceException(HttpStatus.UNPROCESSABLE_CONTENT, "ai-refused", "The AI provider declined this request");
        }
        String result = text.toString();
        if (result.isBlank()) {
            result = finalText(response);
        }
        JsonNode usage = response.path("usage");
        outcome = new Outcome(result,
                usage.has("input_tokens") ? usage.path("input_tokens").asInt() : null,
                usage.has("output_tokens") ? usage.path("output_tokens").asInt() : null);
    }

    /** Falls back to the text parts of the completed response when no deltas were streamed. */
    private static String finalText(JsonNode response) {
        StringBuilder sb = new StringBuilder();
        for (JsonNode item : response.path("output")) {
            for (JsonNode part : item.path("content")) {
                if ("refusal".equals(part.path("type").asString(""))) {
                    throw new AiServiceException(HttpStatus.UNPROCESSABLE_CONTENT, "ai-refused",
                            "The AI provider declined this request");
                }
                if ("output_text".equals(part.path("type").asString(""))) {
                    sb.append(part.path("text").asString(""));
                }
            }
        }
        return sb.toString();
    }
}
