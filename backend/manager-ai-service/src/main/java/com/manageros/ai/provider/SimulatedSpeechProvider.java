package com.manageros.ai.provider;

import com.manageros.ai.api.Contracts;
import java.math.BigDecimal;
import java.util.Base64;

/**
 * Development-only speech provider. It does not transcribe: it returns a clearly labelled sample sentence so
 * the voice flow can be tested end to end without an external service. Refused in the prod profile unless
 * simulated output is explicitly allowed.
 */
public class SimulatedSpeechProvider implements SpeechProvider {

    @Override
    public String name() {
        return "simulated";
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean external() {
        return false;
    }

    @Override
    public boolean simulated() {
        return true;
    }

    @Override
    public Contracts.TranscribeResponse transcribe(Contracts.TranscribeRequest request) {
        long start = System.nanoTime();
        int bytes = Base64.getDecoder().decode(request.audioBase64()).length;
        boolean en = "en".equals(request.language());
        String text = en
                ? "[Simulated transcription — " + (bytes / 1024) + " KB audio received] Follow up on the release plan by Friday."
                : "[Simüle transkripsiyon — " + (bytes / 1024) + " KB ses alındı] Cuma gününe kadar sürüm planını takip et.";
        return new Contracts.TranscribeResponse(text, new Contracts.Usage(name(), "simulated-stt", null, null,
                (System.nanoTime() - start) / 1_000_000, true, BigDecimal.ZERO));
    }
}
