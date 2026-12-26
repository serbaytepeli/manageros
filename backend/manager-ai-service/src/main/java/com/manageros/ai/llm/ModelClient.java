package com.manageros.ai.llm;

import java.util.Map;

/** A language-model backend that returns a JSON document matching {@code schema}. */
public interface ModelClient {

    record Result(String json, Integer inputTokens, Integer outputTokens) {
    }

    String provider();

    String model();

    String processingDestination();

    /** False when usage is covered by a subscription plan rather than billed per token (no cost estimate). */
    default boolean billedPerToken() {
        return true;
    }

    Result completeJson(String system, String user, String schemaName, Map<String, Object> schema);
}
