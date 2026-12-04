package com.manageros.ai.provider;

import com.manageros.ai.api.Contracts;
import com.manageros.ai.error.AiServiceException;
import org.springframework.http.HttpStatus;

/** Used when no speech-to-text provider is configured: voice capture is reported as unavailable. */
public class UnavailableSpeechProvider implements SpeechProvider {

    @Override
    public String name() {
        return "none";
    }

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public boolean external() {
        return false;
    }

    @Override
    public boolean simulated() {
        return false;
    }

    @Override
    public Contracts.TranscribeResponse transcribe(Contracts.TranscribeRequest request) {
        throw new AiServiceException(HttpStatus.SERVICE_UNAVAILABLE, "speech-unavailable",
                "No speech-to-text provider is configured");
    }
}
