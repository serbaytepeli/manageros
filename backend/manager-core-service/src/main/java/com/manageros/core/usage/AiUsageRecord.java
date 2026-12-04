package com.manageros.core.usage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** AI request metadata. Deliberately stores no prompt or response content. */
@Entity
@Table(name = "ai_usage_records")
public class AiUsageRecord {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(nullable = false)
    private String feature;

    private String provider;

    private String model;

    @Column(name = "input_tokens")
    private Integer inputTokens;

    @Column(name = "output_tokens")
    private Integer outputTokens;

    @Column(name = "estimated_cost_usd")
    private BigDecimal estimatedCostUsd;

    @Column(nullable = false)
    private String status;

    @Column(name = "latency_ms")
    private Integer latencyMs;

    @Column(nullable = false)
    private boolean simulated;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AiUsageRecord() {
    }

    public AiUsageRecord(UUID ownerId, String feature, String provider, String model, Integer inputTokens,
                         Integer outputTokens, BigDecimal estimatedCostUsd, String status, Integer latencyMs,
                         boolean simulated, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.ownerId = ownerId;
        this.feature = feature;
        this.provider = provider;
        this.model = model;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
        this.estimatedCostUsd = estimatedCostUsd;
        this.status = status;
        this.latencyMs = latencyMs;
        this.simulated = simulated;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public String getFeature() { return feature; }
    public String getProvider() { return provider; }
    public String getModel() { return model; }
    public Integer getInputTokens() { return inputTokens; }
    public Integer getOutputTokens() { return outputTokens; }
    public BigDecimal getEstimatedCostUsd() { return estimatedCostUsd; }
    public String getStatus() { return status; }
    public Integer getLatencyMs() { return latencyMs; }
    public boolean isSimulated() { return simulated; }
    public Instant getCreatedAt() { return createdAt; }
}
