package com.manageros.ai.provider;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * Indicative list prices (USD per million tokens) used only to show an estimated cost to the user. Unknown
 * models return null rather than a guess.
 */
public final class Pricing {

    private record Price(BigDecimal input, BigDecimal output) {
    }

    private static final Map<String, Price> PRICES = Map.of(
            "claude-opus-5-5", new Price(new BigDecimal("4.00"), new BigDecimal("20.00")),
            "claude-sonnet-5-5", new Price(new BigDecimal("2.00"), new BigDecimal("10.00")),
            "claude-haiku-5-5", new Price(new BigDecimal("0.10"), new BigDecimal("0.50")));

    private Pricing() {
    }

    public static BigDecimal estimate(String model, Integer inputTokens, Integer outputTokens) {
        Price p = PRICES.get(model);
        if (p == null || inputTokens == null || outputTokens == null) {
            return null;
        }
        BigDecimal million = BigDecimal.valueOf(1_000_000);
        return p.input().multiply(BigDecimal.valueOf(inputTokens)).add(p.output().multiply(BigDecimal.valueOf(outputTokens)))
                .divide(million, 6, RoundingMode.HALF_UP);
    }
}
