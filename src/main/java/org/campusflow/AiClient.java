package org.campusflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Server-side access to a configurable chat-completions compatible model. */
@Component
final class AiClient {
    private final String url;
    private final String key;
    private final String model;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    AiClient(@Value("${campusflow.ai.url}") String url, @Value("${campusflow.ai.key}") String key,
             @Value("${campusflow.ai.model}") String model, ObjectMapper json) {
        this.url = url.strip();
        this.key = key.strip();
        this.model = model.strip();
        this.json = json;
    }

    boolean configured() {
        return !url.isEmpty() && !model.isEmpty();
    }

    String complete(List<Map<String,String>> messages) {
        if (!configured()) throw new Problem(HttpStatus.SERVICE_UNAVAILABLE,"AI 服务尚未配置，请联系管理员");
        try {
            var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(75))
                .header("Content-Type","application/json");
            if (!key.isEmpty()) request.header("Authorization","Bearer " + key);
            var body = json.writeValueAsString(Map.of("model",model,"messages",messages,"stream",false));
            var response = http.send(request.POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) throw unavailable();
            String answer = json.readTree(response.body()).path("choices").path(0).path("message").path("content").asText("").strip();
            if (answer.isBlank() || answer.length() > 24000) throw unavailable();
            return answer;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (IOException | IllegalArgumentException e) {
            throw unavailable();
        }
    }

    private static Problem unavailable() {
        return new Problem(HttpStatus.BAD_GATEWAY,"AI 服务暂时无法回答，请稍后重试");
    }
}
