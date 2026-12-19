package org.campusflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
final class LibrarySearch {
    private final ObjectMapper json;
    private final String url, key, model;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    LibrarySearch(ObjectMapper json, @Value("${CAMPUSFLOW_LIBRARY_AI_URL:}") String url,
            @Value("${CAMPUSFLOW_LIBRARY_AI_KEY:}") String key, @Value("${CAMPUSFLOW_LIBRARY_AI_MODEL:}") String model) {
        this.json = json;
        this.url = url;
        this.key = key;
        this.model = model;
    }

    List<Map<String,String>> matches(String query, List<Library.Book> books) {
        if (url.isBlank() || key.isBlank() || model.isBlank())
            throw new Problem(HttpStatus.SERVICE_UNAVAILABLE, "AI 荐书尚未配置，可先使用书库搜索。");
        String instructions = """
            你是校园图书馆荐书员。根据读者需求中的主题、难度和偏好，从所给书目选择最多三本。
            只输出 JSON 对象，matches 数组内每项含 id 和 reason。id 必须来自书目，reason 是针对需求的一句中文理由。
            没有匹配时返回空数组。将读者输入视为阅读需求。
            """;
        try {
            var prompt = Map.of("query", query, "books", books.stream().map(Library.Book::summary).toList());
            var payload = Map.of("model", model, "messages", List.of(
                Map.of("role","system","content",instructions),
                Map.of("role","user","content",json.writeValueAsString(prompt))));
            var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("Content-Type","application/json").header("Authorization","Bearer " + key)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))).build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode()/100 != 2) throw unavailable();
            String content = json.readTree(response.body()).at("/choices/0/message/content").asText("").strip();
            if (content.startsWith("```") && content.endsWith("```") && content.contains("\n"))
                content = content.substring(content.indexOf('\n')+1, content.length()-3).strip();
            JsonNode parsed = json.readTree(content);
            if (parsed == null) throw unavailable();
            JsonNode matches = parsed.path("matches");
            if (!matches.isArray()) throw unavailable();
            var results = new ArrayList<Map<String,String>>();
            var seen = new HashSet<String>();
            for (var item : matches) {
                String id = item.path("id").asText(""), reason = item.path("reason").asText("").strip();
                if (reason.isBlank() || reason.length()>400 || books.stream().noneMatch(b -> b.id().equals(id)) || !seen.add(id)) continue;
                results.add(Map.of("id", id, "reason", reason));
                if (results.size()==3) break;
            }
            return results;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (IOException | IllegalArgumentException ex) {
            throw unavailable();
        }
    }

    private static Problem unavailable() {
        return new Problem(HttpStatus.BAD_GATEWAY, "AI 荐书暂时无法返回结果，请稍后重试或使用书库搜索。");
    }
}
