package org.campusflow;

import static org.campusflow.Inputs.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Shared grading and persistence for classroom questions and private AI self-tests. */
@RestController
@RequestMapping("/api/ai")
class AiPractice {
    private final Db db;
    private final Access access;
    private final AiKnowledge knowledge;
    private final AiQuizGenerator generator;
    private final ObjectMapper json;

    AiPractice(Db db,Access access,AiKnowledge knowledge,AiQuizGenerator generator,ObjectMapper json) {
        this.db=db;this.access=access;this.knowledge=knowledge;this.generator=generator;this.json=json;
    }

    @GetMapping("/classroom/{lesson}")
    Map<String,Object> classroom(HttpServletRequest request,@PathVariable String lesson) {
        var actor=access.actor(request);
        if(!actor.is("teacher")&&!actor.is("student")) throw forbidden();
        var row=access.lesson(actor,lesson,false);
        if(actor.is("student")&&"planned".equals(row.get("state"))) throw forbidden();
        String section=string(row,"section_id");
        String person=actor.is("student")?access.person(actor):"";
        var questions=db.list("""
            SELECT q.*,t.title AS topic_title FROM ai_quizzes q JOIN lesson_topics t ON t.id=q.topic_id
            WHERE t.lesson_id=? AND q.section_id=? AND q.kind='classroom' ORDER BY q.created,q.id
            """,lesson,section);
        var quizzes=new ArrayList<Map<String,Object>>();
        for(var q:questions) quizzes.add(view(q,person,actor.is("teacher")));
        var topics=db.list("SELECT id,title FROM lesson_topics WHERE lesson_id=? ORDER BY page_no,title",lesson);
        return Map.of("lesson",Map.of("id",lesson,"title",row.get("title"),"section",section,"state",row.get("state")),
            "teacher",actor.is("teacher"),"topics",topics,"quizzes",quizzes);
    }

    @PostMapping("/classroom/{lesson}/questions")
    @Transactional
    Map<String,Object> publish(HttpServletRequest request,@PathVariable String lesson,@RequestBody Map<String,Object> input) {
        var actor=access.role(request,"teacher");
        var row=access.lesson(actor,lesson,true);
        String section=string(row,"section_id");
        String topic=required(input,"topic",36);
        exists(db.one("SELECT id FROM lesson_topics WHERE id=? AND lesson_id=?",topic,lesson));
        if("planned".equals(row.get("state"))) throw bad("课程开始后可发布课堂练习");
        String question=required(input,"question",1600),rationale=required(input,"rationale",2500);
        List<String> options=options(input.get("options"));
        int correct=integer(input,"correctIndex",0,3);
        String id=insert(section,topic,null,"classroom",new AiQuizGenerator.Item(question,options,correct,rationale));
        return Map.of("id",id);
    }

    @GetMapping("/self-tests")
    List<Map<String,Object>> selfTests(HttpServletRequest request,@RequestParam String section) {
        var student=access.role(request,"student");
        access.section(student,section,false);
        String person=access.person(student);
        var rows=db.list("""
            SELECT q.*,t.title AS topic_title FROM ai_quizzes q JOIN lesson_topics t ON t.id=q.topic_id
            WHERE q.student_id=? AND q.section_id=? AND q.kind='selftest' ORDER BY q.created DESC,q.id
            """,person,section);
        return rows.stream().map(row->view(row,person,false)).toList();
    }

    @PostMapping("/self-tests")
    Map<String,Object> generate(HttpServletRequest request,@RequestBody Map<String,Object> input) {
        var student=access.role(request,"student");
        String section=required(input,"section",36),nodeId=required(input,"node",36);
        access.section(student,section,false);
        String person=access.person(student);
        var node=knowledge.node(knowledge.nodes(section,false),nodeId);
        var previous=db.list("""
            SELECT q.question FROM ai_quizzes q JOIN lesson_topics t ON t.id=q.topic_id
            WHERE q.section_id=? AND q.student_id=? AND t.title=? ORDER BY q.created DESC LIMIT 8
            """,section,person,node.title()).stream().map(row->string(row,"question")).toList();
        var item=generator.generate(section,node.title(),previous);
        String id=insert(section,node.representative(),person,"selftest",item);
        return Map.of("id",id);
    }

    @GetMapping("/quizzes/{id}")
    Map<String,Object> detail(HttpServletRequest request,@PathVariable String id) {
        var student=access.role(request,"student");
        var quiz=accessible(student,id,false);
        return view(quiz,access.person(student),false);
    }

    @PostMapping("/quizzes/{id}/answer")
    @Transactional
    Map<String,Object> answer(HttpServletRequest request,@PathVariable String id,@RequestBody Map<String,Object> input) {
        var student=access.role(request,"student");
        String person=access.person(student);
        var quiz=accessible(student,id,true);
        int selected=integer(input,"selected",0,3);
        if(db.one("SELECT quiz_id FROM ai_quiz_attempts WHERE quiz_id=? AND student_id=?",id,person)!=null)
            throw bad("该题已提交，请刷新查看结果");
        boolean correct=selected==((Number)quiz.get("correct_index")).intValue();
        db.exec("INSERT INTO ai_quiz_attempts(quiz_id,student_id,selected_index,correct) VALUES(?,?,?,?)",
            id,person,selected,correct);
        return view(quiz,person,false);
    }

    private Map<String,Object> accessible(Access.Actor student,String id,boolean lock) {
        var row=exists(db.one("""
            SELECT q.*,t.title AS topic_title,l.state AS lesson_state FROM ai_quizzes q
            JOIN lesson_topics t ON t.id=q.topic_id JOIN lessons l ON l.id=t.lesson_id AND l.section_id=q.section_id
            WHERE q.id=?
            """+(lock?" FOR UPDATE":""),id));
        access.section(student,string(row,"section_id"),false);
        if("planned".equals(row.get("lesson_state"))) throw forbidden();
        if("selftest".equals(row.get("kind"))&&!access.person(student).equals(row.get("student_id"))) throw missing();
        return row;
    }

    private String insert(String section,String topic,String student,String kind,AiQuizGenerator.Item item) {
        String id=Db.id();
        db.exec("""
            INSERT INTO ai_quizzes(id,section_id,topic_id,student_id,kind,question,options_json,correct_index,rationale)
            VALUES(?,?,?,?,?,?,?,?,?)
            """,id,section,topic,student,kind,item.question(),encode(item.options()),item.correctIndex(),item.rationale());
        return id;
    }

    private Map<String,Object> view(Map<String,Object> quiz,String person,boolean teacher) {
        var result=new LinkedHashMap<String,Object>();
        for(String key:List.of("id","section_id","topic_id","topic_title","kind","question","created"))
            result.put(key,quiz.get(key));
        result.put("options",decode(json,string(quiz,"options_json")));
        var attempt=person.isBlank()?null:db.one("""
            SELECT selected_index,correct,created FROM ai_quiz_attempts WHERE quiz_id=? AND student_id=?
            """,quiz.get("id"),person);
        result.put("attempt",attempt);
        if(teacher||attempt!=null) {
            result.put("correct_index",quiz.get("correct_index"));
            result.put("rationale",quiz.get("rationale"));
        }
        if(teacher) {
            result.put("responses",db.count("SELECT COUNT(*) FROM ai_quiz_attempts WHERE quiz_id=?",quiz.get("id")));
            result.put("correct_count",db.count("SELECT COUNT(*) FROM ai_quiz_attempts WHERE quiz_id=? AND correct=TRUE",quiz.get("id")));
        }
        return result;
    }

    private static List<String> options(Object value) {
        if(!(value instanceof List<?> list)||list.size()!=4) throw bad("请输入四个选项");
        var choices=new ArrayList<String>();
        for(Object choice:list) {
            if(!(choice instanceof String text)||text.isBlank()||text.strip().length()>800) throw bad("选项内容无效");
            choices.add(text.strip());
        }
        if(new HashSet<>(choices).size()!=4) throw bad("选项不能重复");
        return choices;
    }
    private String encode(List<String> value) {
        try { return json.writeValueAsString(value); }
        catch(JsonProcessingException ex) { throw new IllegalStateException("保存选项失败",ex); }
    }
    static List<String> decode(ObjectMapper mapper,String value) {
        try { return mapper.readValue(value,new TypeReference<>(){}); }
        catch(JsonProcessingException ex) { throw new IllegalStateException("读取选项失败",ex); }
    }
}
