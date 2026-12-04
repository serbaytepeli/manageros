package com.manageros.ai.deterministic;

import com.manageros.ai.api.Contracts;
import com.manageros.ai.provider.AiProvider;
import java.math.BigDecimal;

/**
 * Local rule-based provider. Output is always flagged {@code simulated=true} so the app can label it; no data
 * leaves the service.
 */
public class DeterministicProvider implements AiProvider {

    public static final String MODEL = "manageros-rules-v1";
    static final String PROMPT_VERSION = "deterministic@v1";

    @Override
    public String name() {
        return "deterministic";
    }

    @Override
    public String model() {
        return MODEL;
    }

    @Override
    public boolean simulated() {
        return true;
    }

    @Override
    public boolean external() {
        return false;
    }

    @Override
    public String processingDestination() {
        return "local";
    }

    @Override
    public Contracts.CaptureResponse extract(Contracts.CaptureRequest request) {
        long start = System.nanoTime();
        var records = DeterministicCaptureExtractor.extract(request);
        return new Contracts.CaptureResponse(records, usage(start), PROMPT_VERSION);
    }

    @Override
    public Contracts.ReportResponse generate(Contracts.ReportRequest request) {
        long start = System.nanoTime();
        Contracts.ReportResponse r = DeterministicReportWriter.write(request);
        return new Contracts.ReportResponse(r.title(), r.sections(), r.references(), r.warnings(),
                r.clarificationQuestions(), usage(start), PROMPT_VERSION);
    }

    @Override
    public Contracts.RefineResponse refine(Contracts.RefineRequest request) {
        long start = System.nanoTime();
        String text = DeterministicRefiner.refine(request.text(), request.instruction(), request.lang());
        return new Contracts.RefineResponse(text, usage(start), PROMPT_VERSION);
    }

    private Contracts.Usage usage(long start) {
        return new Contracts.Usage(name(), MODEL, null, null, (System.nanoTime() - start) / 1_000_000, true, BigDecimal.ZERO);
    }
}
