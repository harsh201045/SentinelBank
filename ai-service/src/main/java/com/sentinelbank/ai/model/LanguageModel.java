package com.sentinelbank.ai.model;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.sentinelbank.ai.AiExceptions.AiUnavailableException;
import com.sentinelbank.ai.config.AiProperties;

import io.micrometer.core.instrument.Metrics;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The only class that talks to the AI provider. Callers must hide identifiers first (see Pseudonyms).
 *
 * It uses the "chat completions" API that Groq shares with many other providers, so changing the
 * provider means changing the address, the model and the key in application.yml.
 *
 * The model gets no tools, so whatever a log entry or a question tries to make it do,
 * the worst possible result is a wrong text.
 */
@Component
public class LanguageModel {

    private static final Logger log = LoggerFactory.getLogger(LanguageModel.class);

    /** The free limits are per minute, so a short wait often helps. Nobody wants to wait longer than this. */
    private static final Duration LONGEST_WAIT = Duration.ofSeconds(15);

    private final AiProperties properties;
    private final JsonMapper json;
    private final RestClient http;

    public LanguageModel(AiProperties properties, JsonMapper json) {
        this.properties = properties;
        this.json = json;
        Metrics.counter("sentinelbank.ai.requests", "result", "ok"); // from 0, or Prometheus misses the first one
        Metrics.counter("sentinelbank.ai.requests", "result", "failed");
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        requests.setReadTimeout(properties.timeout());
        this.http = RestClient.builder().baseUrl(properties.baseUrl()).requestFactory(requests).build();
    }

    /** Asks for plain text. */
    public String write(String instructions, String input) {
        return ask(request(instructions, input));
    }

    /** Asks for an object. "strict" makes the provider enforce the schema, not just ask for it. */
    public <T> T fillIn(Class<T> type, JsonSchema schema, String instructions, String input) {
        Map<String, Object> request = request(instructions, input);
        request.put("response_format", Map.of("type", "json_schema", "json_schema",
                Map.of("name", schema.name(), "strict", true, "schema", json.readTree(schema.json()))));
        String answer = ask(request);
        try {
            return json.readValue(answer, type);
        } catch (JacksonException e) {
            // Not the cause: its message can contain parts of the answer
            throw new AiUnavailableException("The AI's answer doesn't have the expected form");
        }
    }

    private Map<String, Object> request(String instructions, String input) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("model", properties.model());
        request.put("messages", List.of(Map.of("role", "system", "content", instructions),
                Map.of("role", "user", "content", input)));
        request.put("max_completion_tokens", properties.maxTokens()); // includes the model's thinking
        request.put("reasoning_effort", properties.reasoningEffort());
        return request;
    }

    private String ask(Map<String, Object> request) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new AiUnavailableException("No API key: set GROQ_API_KEY");
        }
        try {
            String answer = answer(sendWithOneRetry(request));
            Metrics.counter("sentinelbank.ai.requests", "result", "ok").increment();
            return answer;
        } catch (AiUnavailableException e) {
            Metrics.counter("sentinelbank.ai.requests", "result", "failed").increment();
            throw e;
        }
    }

    private JsonNode sendWithOneRetry(Map<String, Object> request) {
        try {
            return send(request);
        } catch (RestClientResponseException e) {
            Duration wait = waitBeforeRetry(e);
            if (wait == null) {
                throw failed(e);
            }
            log.warn("AI provider returned HTTP {}, trying again in {} ms", e.getStatusCode().value(), wait.toMillis());
            pause(wait);
        } catch (RestClientException e) {
            throw new AiUnavailableException("The AI provider can't be reached", e);
        }
        try {
            return send(request);
        } catch (RestClientResponseException e) {
            throw failed(e);
        } catch (RestClientException e) {
            throw new AiUnavailableException("The AI provider can't be reached", e);
        }
    }

    private JsonNode send(Map<String, Object> request) {
        return http.post().uri("/chat/completions").headers(headers -> headers.setBearerAuth(properties.apiKey()))
                .contentType(MediaType.APPLICATION_JSON).body(json.writeValueAsString(request))
                .retrieve().body(JsonNode.class);
    }

    private static String answer(JsonNode response) {
        JsonNode choice = response == null ? null : response.at("/choices/0");
        // "length" would be a text cut off in the middle
        if (choice == null || !"stop".equals(choice.path("finish_reason").asString(""))) {
            throw new AiUnavailableException("The AI stopped early");
        }
        String text = choice.at("/message/content").asString("").strip();
        if (text.isEmpty()) {
            throw new AiUnavailableException("The AI's answer is empty");
        }
        return text;
    }

    /** null: trying again makes no sense. */
    private static Duration waitBeforeRetry(RestClientResponseException e) {
        int status = e.getStatusCode().value();
        if (status != 429 && status < 500) {
            return null;
        }
        String header = e.getResponseHeaders() != null ? e.getResponseHeaders().getFirst("Retry-After") : null;
        Duration wait = Duration.ofSeconds(1);
        if (header != null) {
            try {
                wait = Duration.ofMillis((long) (Double.parseDouble(header) * 1000));
            } catch (NumberFormatException ignored) {
                // a date instead of seconds: keep the default
            }
        }
        return wait.compareTo(LONGEST_WAIT) > 0 ? null : wait;
    }

    /** Only the status: the response body can repeat parts of what we sent. */
    private static AiUnavailableException failed(RestClientResponseException e) {
        int status = e.getStatusCode().value();
        return new AiUnavailableException(switch (status) {
            case 401, 403 -> "The AI provider refused the API key (HTTP " + status + ")";
            case 429 -> "The AI provider's usage limit is reached (HTTP 429)";
            default -> "The AI provider returned HTTP " + status;
        });
    }

    private static void pause(Duration wait) {
        try {
            Thread.sleep(wait);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiUnavailableException("Interrupted while waiting for the AI provider");
        }
    }
}
