package com.manageros.ai.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.manageros.ai.api.Contracts;
import com.manageros.ai.config.AiServiceProperties;
import com.manageros.ai.error.AiServiceException;
import com.manageros.ai.provider.SpeechProvider;
import java.util.Base64;
import java.util.Map;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Speech-to-text via the OpenAI audio transcription endpoint. Audio is never stored by this service. */
public class OpenAiSpeechProvider implements SpeechProvider {

    private static final Map<String, String> EXTENSIONS = Map.of("audio/m4a", "m4a", "audio/x-m4a", "m4a",
            "audio/mp4", "mp4", "audio/aac", "aac", "audio/mpeg", "mp3", "audio/wav", "wav", "audio/x-wav", "wav",
            "audio/webm", "webm", "audio/3gpp", "3gp", "audio/ogg", "ogg");

    private final RestClient http;
    private final AiServiceProperties.OpenAi config;

    public OpenAiSpeechProvider(AiServiceProperties.OpenAi config) {
        if (config.apiKey() == null || config.apiKey().isBlank()) {
            throw new IllegalStateException("MANAGEROS_OPENAI_API_KEY is required when speech-provider=openai");
        }
        this.config = config;
        this.http = OpenAiModelClient.restClient(config);
    }

    @Override
    public String name() {
        return "openai";
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean external() {
        return true;
    }

    @Override
    public boolean simulated() {
        return false;
    }

    @Override
    public Contracts.TranscribeResponse transcribe(Contracts.TranscribeRequest request) {
        byte[] audio;
        try {
            audio = Base64.getDecoder().decode(request.audioBase64());
        } catch (IllegalArgumentException e) {
            throw new AiServiceException(HttpStatus.BAD_REQUEST, "invalid-audio", "Audio payload is not valid base64");
        }
        String ext = EXTENSIONS.getOrDefault(request.mimeType(), "m4a");
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(audio) {
            @Override
            public String getFilename() {
                return "capture." + ext;
            }
        });
        form.add("model", config.transcriptionModel());
        form.add("language", "en".equals(request.language()) ? "en" : "tr");
        long start = System.nanoTime();
        JsonNode response;
        try {
            response = http.post().uri("/v1/audio/transcriptions").contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form).retrieve().body(JsonNode.class);
        } catch (RestClientException e) {
            throw AiServiceException.providerUnavailable("The speech provider could not process the audio", e);
        }
        String text = response == null ? "" : response.path("text").asText("");
        if (text.isBlank()) {
            throw AiServiceException.invalidOutput("The speech provider returned no text");
        }
        return new Contracts.TranscribeResponse(text, new Contracts.Usage(name(), config.transcriptionModel(), null, null,
                (System.nanoTime() - start) / 1_000_000, false, null));
    }
}
