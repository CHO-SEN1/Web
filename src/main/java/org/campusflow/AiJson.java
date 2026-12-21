package org.campusflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.springframework.http.HttpStatus;

final class AiJson {
    private AiJson() {}
    static JsonNode object(ObjectMapper json,String value) throws IOException {
        String answer=value.strip();
        if(answer.startsWith("```")) {
            int start=answer.indexOf('\n'),end=answer.lastIndexOf("```");
            if(start<0||end<=start)throw invalid();
            answer=answer.substring(start+1,end).strip();
        }
        var parsed=json.readTree(answer);
        if(parsed==null||!parsed.isObject())throw invalid();
        return parsed;
    }
    static String text(JsonNode value,int max) {
        if(!value.isTextual()||value.asText().isBlank()||value.asText().length()>max)throw invalid();
        return value.asText().strip();
    }
    static Problem invalid() {return new Problem(HttpStatus.BAD_GATEWAY,"AI 返回内容格式不完整，请重试");}
}
