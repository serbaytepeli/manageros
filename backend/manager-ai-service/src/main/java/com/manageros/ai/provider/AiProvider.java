package com.manageros.ai.provider;

import com.manageros.ai.api.Contracts;

/** A text-generation provider. Implementations must never log prompt content or model output. */
public interface AiProvider {

    String name();

    String model();

    /** True when output is produced by rules rather than a language model. */
    boolean simulated();

    /** True when data leaves this service (third-party processing). */
    boolean external();

    String processingDestination();

    Contracts.CaptureResponse extract(Contracts.CaptureRequest request);

    Contracts.ReportResponse generate(Contracts.ReportRequest request);

    Contracts.RefineResponse refine(Contracts.RefineRequest request);
}
