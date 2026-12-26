package com.manageros.ai.prompt;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Versioned system prompts loaded from {@code classpath:prompts/<name>.<version>.md}. The version id
 * (e.g. {@code capture-extract@v1}) is returned with every response and stored with generated content.
 */
@Component
public class PromptLibrary {

    public record Prompt(String id, String text) {
    }

    public static final String CAPTURE = "capture-extract";
    public static final String REPORT = "report-generate";
    public static final String REFINE = "refine";
    private static final String CAPTURE_VERSION = "v4";
    private static final String VERSION = "v1";

    private final Prompt capture;
    private final Prompt report;
    private final Prompt refine;

    public PromptLibrary() {
        this.capture = load(CAPTURE, CAPTURE_VERSION);
        this.report = load(REPORT, VERSION);
        this.refine = load(REFINE, VERSION);
    }

    public Prompt capture() {
        return capture;
    }

    public Prompt report() {
        return report;
    }

    public Prompt refine() {
        return refine;
    }

    public List<String> versions() {
        return List.of(capture.id(), report.id(), refine.id());
    }

    private static Prompt load(String name, String version) {
        String path = "prompts/" + name + "." + version + ".md";
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new Prompt(name + "@" + version, new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Missing prompt resource " + path, e);
        }
    }
}
