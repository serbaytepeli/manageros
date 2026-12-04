package com.manageros.ai.provider;

import com.manageros.ai.api.Contracts;

/** Speech-to-text provider. */
public interface SpeechProvider {

    String name();

    boolean available();

    boolean external();

    boolean simulated();

    Contracts.TranscribeResponse transcribe(Contracts.TranscribeRequest request);
}
