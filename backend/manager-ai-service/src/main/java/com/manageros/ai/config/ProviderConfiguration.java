package com.manageros.ai.config;

import tools.jackson.databind.ObjectMapper;
import com.manageros.ai.deterministic.DeterministicProvider;
import com.manageros.ai.llm.AnthropicModelClient;
import com.manageros.ai.llm.ChatGptSubscriptionModelClient;
import com.manageros.ai.llm.LlmProvider;
import com.manageros.ai.llm.OpenAiModelClient;
import com.manageros.ai.llm.OpenAiSpeechProvider;
import com.manageros.ai.prompt.PromptLibrary;
import com.manageros.ai.provider.AiProvider;
import com.manageros.ai.provider.SimulatedSpeechProvider;
import com.manageros.ai.provider.SpeechProvider;
import com.manageros.ai.provider.UnavailableSpeechProvider;
import java.time.Clock;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
public class ProviderConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ProviderConfiguration.class);

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    AiProvider aiProvider(AiServiceProperties props, PromptLibrary prompts, ObjectMapper mapper, Environment env) {
        guardSimulated(props, env, props.simulatedProvider(), "manageros.ai.provider=deterministic");
        AiProvider provider = switch (props.provider()) {
            case AiServiceProperties.ANTHROPIC -> new LlmProvider(new AnthropicModelClient(props.anthropic()), prompts, mapper);
            case AiServiceProperties.OPENAI -> new LlmProvider(new OpenAiModelClient(props.openai(), mapper), prompts, mapper);
            case AiServiceProperties.CHATGPT_SUBSCRIPTION ->
                    new LlmProvider(new ChatGptSubscriptionModelClient(props.chatgpt(), mapper), prompts, mapper);
            default -> new DeterministicProvider();
        };
        log.info("AI provider: {} (model={}, external={}, simulated={})", provider.name(), provider.model(),
                provider.external(), provider.simulated());
        return provider;
    }

    @Bean
    SpeechProvider speechProvider(AiServiceProperties props, Environment env) {
        guardSimulated(props, env, AiServiceProperties.SIMULATED.equals(props.speechProvider()), "manageros.ai.speech-provider=simulated");
        SpeechProvider provider = switch (props.speechProvider()) {
            case AiServiceProperties.OPENAI -> new OpenAiSpeechProvider(props.openai());
            case AiServiceProperties.SIMULATED -> new SimulatedSpeechProvider();
            default -> new UnavailableSpeechProvider();
        };
        log.info("Speech provider: {} (available={}, external={}, simulated={})", provider.name(), provider.available(),
                provider.external(), provider.simulated());
        return provider;
    }

    /** Simulated output must never be used silently in production: it needs an explicit opt-in. */
    static void guardSimulated(AiServiceProperties props, Environment env, boolean simulated, String setting) {
        boolean prod = Arrays.asList(env.getActiveProfiles()).contains("prod");
        if (prod && simulated && !props.allowSimulated()) {
            throw new IllegalStateException(setting + " produces simulated output and is not allowed in the prod profile. "
                    + "Configure a real provider or set MANAGEROS_AI_ALLOW_SIMULATED=true to accept clearly labelled simulated output.");
        }
    }
}
