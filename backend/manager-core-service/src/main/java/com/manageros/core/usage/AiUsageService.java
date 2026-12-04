package com.manageros.core.usage;

import com.manageros.core.ai.AiContracts;
import com.manageros.core.common.time.TimeService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiUsageService {

    public record FeatureUsage(String feature, long requests, long failures, long inputTokens, long outputTokens) {
    }

    public record UsageSummary(Instant since, long totalRequests, long failedRequests, long simulatedRequests,
                               long inputTokens, long outputTokens, BigDecimal estimatedCostUsd, int dailyLimit,
                               long usedToday, List<FeatureUsage> byFeature) {
    }

    private final AiUsageRepository repository;
    private final TimeService time;

    public AiUsageService(AiUsageRepository repository, TimeService time) {
        this.repository = repository;
        this.time = time;
    }

    /** Usage is recorded in its own transaction so failures are tracked even when the caller rolls back. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(UUID ownerId, String feature, AiContracts.Usage usage, String status, long fallbackLatencyMs) {
        repository.save(new AiUsageRecord(ownerId, feature,
                usage == null ? null : usage.provider(), usage == null ? null : usage.model(),
                usage == null ? null : usage.inputTokens(), usage == null ? null : usage.outputTokens(),
                usage == null ? null : usage.estimatedCostUsd(), status,
                (int) Math.min(Integer.MAX_VALUE, usage != null && usage.latencyMs() != null ? usage.latencyMs() : fallbackLatencyMs),
                usage != null && usage.simulated(), time.now()));
    }

    @Transactional(readOnly = true)
    public long usedInLast24h(UUID ownerId) {
        return repository.countByOwnerIdAndCreatedAtAfter(ownerId, time.now().minus(Duration.ofHours(24)));
    }

    @Transactional(readOnly = true)
    public UsageSummary summary(UUID ownerId, int days, int dailyLimit) {
        Instant since = time.now().minus(Duration.ofDays(Math.max(1, Math.min(days, 365))));
        List<AiUsageRecord> records = repository.findAllByOwnerIdAndCreatedAtAfterOrderByCreatedAtDesc(ownerId, since);
        Map<String, long[]> byFeature = new LinkedHashMap<>();
        BigDecimal cost = BigDecimal.ZERO;
        long in = 0, out = 0, failed = 0, simulated = 0;
        for (AiUsageRecord r : records) {
            long[] agg = byFeature.computeIfAbsent(r.getFeature(), k -> new long[4]);
            agg[0]++;
            if (!"SUCCESS".equals(r.getStatus())) {
                agg[1]++;
                failed++;
            }
            agg[2] += Objects.requireNonNullElse(r.getInputTokens(), 0);
            agg[3] += Objects.requireNonNullElse(r.getOutputTokens(), 0);
            in += Objects.requireNonNullElse(r.getInputTokens(), 0);
            out += Objects.requireNonNullElse(r.getOutputTokens(), 0);
            if (r.isSimulated()) {
                simulated++;
            }
            if (r.getEstimatedCostUsd() != null) {
                cost = cost.add(r.getEstimatedCostUsd());
            }
        }
        List<FeatureUsage> features = byFeature.entrySet().stream()
                .map(e -> new FeatureUsage(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2], e.getValue()[3]))
                .toList();
        return new UsageSummary(since, records.size(), failed, simulated, in, out, cost, dailyLimit,
                usedInLast24h(ownerId), features);
    }
}
