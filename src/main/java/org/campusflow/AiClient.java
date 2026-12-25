package org.campusflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Server-side access to a configurable chat-completions compatible model. */
@Component
final class AiClient {
    private final String url;
    private final String key;
    private final String model;
    private final boolean vision;
    private final ObjectMapper json;
    private final AiUsage usage;
    private final int maxOutput;
    private final Semaphore capacity;
    private final Set<String> active=ConcurrentHashMap.newKeySet();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    AiClient(@Value("${campusflow.ai.url}") String url, @Value("${campusflow.ai.key}") String key,
             @Value("${campusflow.ai.model}") String model, @Value("${campusflow.ai.vision}") String vision, ObjectMapper json,AiUsage usage,
             @Value("${campusflow.ai.max-output-tokens}") int maxOutput,
             @Value("${campusflow.ai.concurrent-requests}") int concurrency) {
        this.url = url.strip();
        this.key = key.strip();
        this.model = model.strip();
        this.vision = "true".equalsIgnoreCase(vision.strip()) || ("auto".equalsIgnoreCase(vision.strip()) && isDeepSeekFlash(this.url,this.model));
        this.json = json;
        this.usage=usage;
        this.maxOutput=Math.max(256,Math.min(8192,maxOutput));
        this.capacity=new Semaphore(Math.max(1,concurrency),true);
    }

    boolean configured() {
        return !url.isEmpty() && !model.isEmpty();
    }

    boolean visionConfigured() { return configured()&&vision; }

    private static boolean isDeepSeekFlash(String url,String model) {
        try {return "api.deepseek.com".equalsIgnoreCase(URI.create(url).getHost())&&("deepseek-flash".equals(model)||"deepseek-v4-flash-vision-exp".equals(model));}
        catch(IllegalArgumentException ex){return false;}
    }

    String complete(List<Map<String,String>> messages) {
        return complete(messages,"learning",null);
    }

    String complete(List<Map<String,String>> messages,String purpose) {
        return complete(messages,purpose,null);
    }

    String complete(List<? extends Map<String,?>> messages,String purpose,Consumer<String> delta) {
        if (!configured()) throw new Problem(HttpStatus.SERVICE_UNAVAILABLE,"AI 服务尚未配置，请联系管理员");
        String actor=usage.actor(),scope=Schools.current().id()+":"+actor;
        if(!active.add(scope)) throw new Problem(HttpStatus.TOO_MANY_REQUESTS,"已有 AI 请求正在处理中");
        if(!capacity.tryAcquire()) {
            active.remove(scope);
            throw new Problem(HttpStatus.TOO_MANY_REQUESTS,"AI 正在为其他同学服务，请稍后重试");
        }
        AiUsage.Reservation reservation=null;
        JsonNode tokens=null;
        boolean success=false;
        try {
            int estimatedTokens=maxOutput+messages.stream().mapToInt(m->estimateContent(m.get("content"))+12).sum();
            reservation=usage.reserve(actor,model,purpose,estimatedTokens);
            var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(75))
                .header("Content-Type","application/json");
            if (!key.isEmpty()) request.header("Authorization","Bearer " + key);
            var parameters=new LinkedHashMap<String,Object>(Map.of("model",model,"messages",messages,"stream",delta!=null,"max_tokens",maxOutput));
            if(delta!=null) parameters.put("stream_options",Map.of("include_usage",true));
            if("api.deepseek.com".equalsIgnoreCase(URI.create(url).getHost())) {
                parameters.put("thinking",Map.of("type","disabled"));
                if(delta==null&&!"chat".equals(purpose)&&!"learning".equals(purpose))
                    parameters.put("response_format",Map.of("type","json_object"));
            }
            var body=json.writeValueAsString(parameters);
            var call=request.POST(HttpRequest.BodyPublishers.ofString(body)).build();
            String answer;
            if(delta==null) {
                var response=http.send(call,HttpResponse.BodyHandlers.ofString());
                if(response.statusCode()<200||response.statusCode()>=300) throw unavailable();
                var parsed=json.readTree(response.body());
                tokens=parsed.path("usage");
                var choice=parsed.path("choices").path(0);
                requireNormalFinish(choice.path("finish_reason").asText(""));
                answer=choice.path("message").path("content").asText("").strip();
            } else {
                var response=http.send(call,HttpResponse.BodyHandlers.ofLines());
                try(var lines=response.body()) {
                    if(response.statusCode()<200||response.statusCode()>=300) throw unavailable();
                    var text=new StringBuilder();
                    var iterator=lines.iterator();
                    boolean completed=false;
                    String finishReason="";
                    while(iterator.hasNext()) {
                        String line=iterator.next();
                        if(!line.startsWith("data:"))continue;
                        String data=line.substring(5).strip();
                        if(data.equals("[DONE]")) {
                            completed=true;
                            break;
                        }
                        var part=json.readTree(data);
                        if(part.hasNonNull("usage"))tokens=part.path("usage");
                        if(part.hasNonNull("error"))throw unavailable();
                        var choice=part.path("choices").path(0);
                        String reason=choice.path("finish_reason").asText("");
                        if(!reason.isBlank()&&finishReason.isBlank())finishReason=reason;
                        String content=choice.path("delta").path("content").asText("");
                        if(!content.isEmpty()) {text.append(content);delta.accept(content);}
                        if(text.length()>24000)throw unavailable();
                    }
                    if(!completed)throw unavailable();
                    requireNormalFinish(finishReason);
                    answer=text.toString().strip();
                }
            }
            if (answer.isBlank() || answer.length() > 24000) throw unavailable();
            success=true;
            return answer;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (IOException | IllegalArgumentException | java.io.UncheckedIOException e) {
            throw unavailable();
        } finally {
            try {if(reservation!=null)usage.finish(reservation,tokens,success);}
            finally {capacity.release();active.remove(scope);}
        }
    }

    private static void requireNormalFinish(String reason) {
        if(reason.isBlank()||"stop".equals(reason))return;
        if("length".equals(reason))throw new Problem(HttpStatus.BAD_GATEWAY,"AI 回答达到输出上限，请缩小问题范围后重试");
        if("content_filter".equals(reason))throw new Problem(HttpStatus.BAD_GATEWAY,"AI 未能完成本次回答，请调整问题后重试");
        throw unavailable();
    }

    private static int estimateContent(Object content) {
        if(content instanceof String text)return text.length();
        if(content instanceof List<?> parts) {
            int total=0;
            for(Object part:parts)if(part instanceof Map<?,?> map) {
                if("image_url".equals(map.get("type")))total+=1024;
                else if(map.get("text") instanceof String text)total+=text.length();
            }
            return total;
        }
        return 0;
    }

    private static Problem unavailable() {
        return new Problem(HttpStatus.BAD_GATEWAY,"AI 服务暂时无法回答，请稍后重试");
    }
}
