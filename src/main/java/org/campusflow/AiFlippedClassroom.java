package org.campusflow;

import static org.campusflow.Inputs.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ai/flip")
class AiFlippedClassroom {
    private final Db db;
    private final Access access;
    private final AiFlipCoach coach;
    private final ObjectMapper json;

    AiFlippedClassroom(Db db,Access access,AiFlipCoach coach,ObjectMapper json) {
        this.db=db;
        this.access=access;
        this.coach=coach;
        this.json=json;
    }

    @GetMapping("/sections/{section}")
    Map<String,Object> overview(HttpServletRequest request,@PathVariable String section) {
        var student=access.role(request,"student");
        access.section(student,section,false);
        var topics=db.list("""
            SELECT t.id,t.title,t.page_no,l.id AS lesson_id,l.title AS lesson_title
            FROM lesson_topics t JOIN lessons l ON l.id=t.lesson_id
            WHERE l.section_id=? AND l.state<>'planned' ORDER BY l.held_on DESC,t.title,t.id
            """,section);
        var sessions=db.list("""
            SELECT id,topic_title,state,updated,correct FROM ai_flip_sessions
            WHERE student_id=? AND section_id=? ORDER BY updated DESC,id
            """,access.person(student),section);
        return Map.of("topics",topics,"sessions",sessions);
    }

    @PostMapping("/sessions")
    @Transactional
    Map<String,Object> create(HttpServletRequest request,@RequestBody Map<String,Object> input) {
        var student=access.role(request,"student");
        String section=required(input,"section",36);
        String topic=required(input,"topic",36);
        access.section(student,section,false);
        var row=exists(db.one("""
            SELECT t.id,t.title FROM lesson_topics t JOIN lessons l ON l.id=t.lesson_id
            WHERE t.id=? AND l.section_id=? AND l.state<>'planned'
            """,topic,section));
        String id=Db.id();
        db.exec("""
            INSERT INTO ai_flip_sessions(id,student_id,section_id,topic_id,topic_title,state)
            VALUES(?,?,?,?,?,'explain')
            """,id,access.person(student),section,topic,row.get("title"));
        return Map.of("id",id);
    }

    @GetMapping("/sessions/{id}")
    Map<String,Object> detail(HttpServletRequest request,@PathVariable String id) {
        return view(owned(request,id,false));
    }

    @PostMapping("/sessions/{id}/explanation")
    Map<String,Object> explain(HttpServletRequest request,@PathVariable String id,@RequestBody Map<String,Object> input) {
        var row=owned(request,id,false);
        expect(row,"explain");
        String explanation=required(input,"explanation",4000);
        var context=coach.context(string(row,"section_id"),string(row,"topic_title"));
        var feedback=coach.followUp(context,explanation);
        int changed=db.exec("""
            UPDATE ai_flip_sessions SET initial_explanation=?,initial_feedback=?,key_condition=?,misconception=?,
                follow_up=?,material_based=?,state='revise',updated=CURRENT_TIMESTAMP WHERE id=? AND state='explain'
            """,explanation,feedback.feedback(),feedback.keyCondition(),feedback.misconception(),feedback.question(),context.materialBased(),id);
        if(changed!=1)throw bad("练习进度已更新，请刷新后继续");
        return view(owned(request,id,false));
    }

    @PostMapping("/sessions/{id}/revision")
    Map<String,Object> revise(HttpServletRequest request,@PathVariable String id,@RequestBody Map<String,Object> input) {
        var row=owned(request,id,false);
        expect(row,"revise");
        String revision=required(input,"revision",4000);
        var context=coach.context(string(row,"section_id"),string(row,"topic_title"));
        var variant=coach.variant(context,string(row,"initial_explanation"),string(row,"follow_up"),revision,
            string(row,"key_condition"),string(row,"misconception"));
        int changed=db.exec("""
            UPDATE ai_flip_sessions SET revision=?,revision_feedback=?,variant_question=?,variant_options=?,
                correct_index=?,rationale=?,state='test',updated=CURRENT_TIMESTAMP WHERE id=? AND state='revise'
            """,revision,variant.feedback(),variant.question(),encodeOptions(variant.options()),
            variant.correctIndex(),variant.rationale(),id);
        if(changed!=1)throw bad("练习进度已更新，请刷新后继续");
        return view(owned(request,id,false));
    }

    @PostMapping("/sessions/{id}/answer")
    @Transactional
    Map<String,Object> answer(HttpServletRequest request,@PathVariable String id,@RequestBody Map<String,Object> input) {
        var row=owned(request,id,true);
        expect(row,"test");
        int selected=integer(input,"selected",0,3);
        boolean correct=selected==((Number)row.get("correct_index")).intValue();
        db.exec("""
            UPDATE ai_flip_sessions SET selected_index=?,correct=?,state='completed',updated=CURRENT_TIMESTAMP WHERE id=?
            """,selected,correct,id);
        return view(owned(request,id,false));
    }

    private Map<String,Object> owned(HttpServletRequest request,String id,boolean lock) {
        var student=access.role(request,"student");
        var row=exists(db.one("SELECT * FROM ai_flip_sessions WHERE id=? AND student_id=?"+
            (lock?" FOR UPDATE":""),id,access.person(student)));
        access.section(student,string(row,"section_id"),false);
        return row;
    }

    private static void expect(Map<String,Object> row,String state) {
        if (!state.equals(row.get("state"))) throw bad("练习进度已更新，请刷新后继续");
    }

    private Map<String,Object> view(Map<String,Object> row) {
        var result=new LinkedHashMap<String,Object>();
        for (String key:List.of("id","section_id","topic_id","topic_title","state","created","updated",
            "initial_explanation","follow_up","revision","variant_question","material_based"))
            result.put(key,row.get(key));
        String options=string(row,"variant_options");
        if (!options.isBlank()) result.put("options",decodeOptions(options));
        if ("completed".equals(row.get("state"))) {
            for (String key:List.of("initial_feedback","key_condition","misconception","revision_feedback",
                "correct_index","selected_index","correct","rationale")) result.put(key,row.get(key));
        }
        return result;
    }

    private String encodeOptions(List<String> options) {
        try { return json.writeValueAsString(options); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("保存选项失败",ex); }
    }

    private List<String> decodeOptions(String value) {
        try { return json.readValue(value,new TypeReference<>() {}); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("读取选项失败",ex); }
    }
}
