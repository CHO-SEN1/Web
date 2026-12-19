package org.campusflow;

import static org.campusflow.Inputs.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
final class AiDiagnostic {
    private final Db db;
    private final AiClient client;
    private final ObjectMapper json;
    AiDiagnostic(Db db,AiClient client,ObjectMapper json){this.db=db;this.client=client;this.json=json;}

    Map<String,Object> diagnose(String person,String section,AiStudyAnalysis.Report report) {
        try {
            var evidence=new ArrayList<Map<String,Object>>();
            for(int i=0;i<report.evidence().size();i++)evidence.add(Map.of("ref","E"+(i+1),"answer",report.evidence().get(i)));
            var clues=new ArrayList<Map<String,Object>>();
            for(int i=0;i<report.clues().size();i++)clues.add(Map.of("ref","C"+(i+1),"clue",report.clues().get(i)));
            if(evidence.isEmpty()&&clues.isEmpty())return Map.of("summary","暂无可用学习证据，请先完成诊断题。","observations",List.of(),"steps",List.of("完成一次针对性自测"));
            String data=json.writeValueAsString(Map.of("knowledge",report.node().title(),"status",report.status(),"evidence",evidence,"clues",clues));
            String hash=hash(data);
            var old=db.one("SELECT evidence_hash,result_json FROM ai_diagnostics WHERE student_id=? AND section_id=? AND node_id=?",
                person,section,report.node().id());
            if(old!=null&&hash.equals(old.get("evidence_hash")))return json.readValue(string(old,"result_json"),new com.fasterxml.jackson.core.type.TypeReference<>(){});
            var result=AiJson.object(json,client.complete(List.of(Map.of("role","system","content","""
                分析知识点学习证据。作答是能力证据，提问和反馈只是线索。选错选项不能证明具体思维过程，错因须标为可能。
                每条观察引用明确提供的 E 或 C 编号，不允许编造。不要修改系统掌握状态。给出针对性的可执行复习步骤。
                只返回 JSON：{"summary":"概括","observations":[{"ref":"E1","finding":"有证据的观察或待验证推测"}],"steps":["下一步"]}。
                """),Map.of("role","user","content",data)),"diagnosis"));
            String summary=AiJson.text(result.path("summary"),1500);
            var observations=new ArrayList<Map<String,String>>();
            for(JsonNode item:result.path("observations")) {
                String ref=item.path("ref").asText();
                if(evidence.stream().noneMatch(e->ref.equals(e.get("ref")))&&clues.stream().noneMatch(e->ref.equals(e.get("ref"))))continue;
                observations.add(Map.of("ref",ref,"finding",AiJson.text(item.path("finding"),1000)));
                if(observations.size()>=8)break;
            }
            var steps=new ArrayList<String>();
            for(var item:result.path("steps")){steps.add(AiJson.text(item,500));if(steps.size()>=5)break;}
            var valid=Map.<String,Object>of("summary",summary,"observations",observations,"steps",steps);
            db.exec("""
                INSERT INTO ai_diagnostics(student_id,section_id,node_id,evidence_hash,result_json) VALUES(?,?,?,?,?)
                ON DUPLICATE KEY UPDATE evidence_hash=VALUES(evidence_hash),result_json=VALUES(result_json),updated=CURRENT_TIMESTAMP
                """,person,section,report.node().id(),hash,json.writeValueAsString(valid));
            return valid;
        }catch(IOException ex){throw AiJson.invalid();}
    }
    private static String hash(String value) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }
}
