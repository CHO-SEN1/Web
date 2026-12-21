package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ai")
class AiStudy {
    private final Db db;
    private final Access access;
    private final AiKnowledge knowledge;
    private final AiStudyAnalysis analysis;
    private final AiGraphAssistant assistant;
    private final AiDiagnostic diagnostic;

    AiStudy(Db db,Access access,AiKnowledge knowledge,AiStudyAnalysis analysis,AiGraphAssistant assistant,AiDiagnostic diagnostic) {
        this.db=db;this.access=access;this.knowledge=knowledge;this.analysis=analysis;this.assistant=assistant;this.diagnostic=diagnostic;
    }

    @GetMapping("/analysis/{section}")
    List<AiStudyAnalysis.Report> report(HttpServletRequest request,@PathVariable String section) {
        var student=access.role(request,"student");
        access.section(student,section,false);
        return analysis.reports(section,student,access.person(student),knowledge.nodes(section,false));
    }

    @GetMapping("/analysis/{section}/nodes/{node}")
    Map<String,Object> detail(HttpServletRequest request,@PathVariable String section,@PathVariable String node) {
        var student=access.role(request,"student");
        access.section(student,section,false);
        var nodes=knowledge.nodes(section,false);
        var target=knowledge.node(nodes,node);
        var report=analysis.reports(section,student,access.person(student),nodes).stream()
            .filter(r->r.node().id().equals(node)).findFirst().orElseThrow(Inputs::missing);
        return Map.of("report",report,"resources",knowledge.resources(section,target),
            "related",knowledge.edges(section,nodes).stream().filter(e->e.from().equals(node)||e.to().equals(node)).toList());
    }

    @PostMapping("/analysis/{section}/nodes/{node}/diagnose")
    Map<String,Object> diagnose(HttpServletRequest request,@PathVariable String section,@PathVariable String node) {
        var student=access.role(request,"student");access.section(student,section,false);
        String person=access.person(student);
        var report=analysis.reports(section,student,person,knowledge.nodes(section,false)).stream()
            .filter(r->r.node().id().equals(node)).findFirst().orElseThrow(Inputs::missing);
        return diagnostic.diagnose(person,section,report);
    }

    @GetMapping("/review-progress/{section}")
    List<Map<String,Object>> progress(HttpServletRequest request,@PathVariable String section) {
        var student=access.role(request,"student");access.section(student,section,false);
        return db.list("SELECT node_id,reviewed,next_review,updated FROM ai_review_progress WHERE student_id=? AND section_id=?",
            access.person(student),section);
    }

    @PostMapping("/review-progress/{section}/{node}")
    Map<String,Object> progress(HttpServletRequest request,@PathVariable String section,@PathVariable String node,@RequestBody Map<String,Object> input) {
        var student=access.role(request,"student");access.section(student,section,false);
        knowledge.node(knowledge.nodes(section,false),node);
        boolean done=flag(input,"reviewed");
        var date=done?Db.today().plusDays(3):null;
        db.exec("""
            INSERT INTO ai_review_progress(student_id,section_id,node_id,reviewed,next_review) VALUES(?,?,?,?,?)
            ON DUPLICATE KEY UPDATE reviewed=VALUES(reviewed),next_review=VALUES(next_review),updated=CURRENT_TIMESTAMP
            """,access.person(student),section,node,done,date);
        return Map.of("ok",true);
    }

    @GetMapping("/review/{section}")
    List<AiStudyAnalysis.Report> review(HttpServletRequest request,@PathVariable String section) {
        return report(request,section).stream().filter(r->!r.status().equals("mastered"))
            .sorted(Comparator.comparingInt(AiStudyAnalysis.Report::priority)
                .thenComparing(Comparator.comparingInt(AiStudyAnalysis.Report::recentWrong).reversed())).toList();
    }

    @GetMapping("/knowledge/{section}")
    Map<String,Object> graph(HttpServletRequest request,@PathVariable String section) {
        var actor=access.actor(request);
        if(!actor.is("student")&&!actor.is("teacher")) throw forbidden();
        var info=access.section(actor,section,false);
        var nodes=knowledge.nodes(section,actor.is("teacher"));
        var reports=actor.is("student")?analysis.reports(section,actor,access.person(actor),nodes):List.of();
        var lessons=actor.is("teacher")?db.list("SELECT id,title FROM lessons WHERE section_id=? AND state<>'planned' ORDER BY held_on,id",section):List.of();
        return Map.of("section",Map.of("id",section,"title",info.get("title")),"nodes",nodes,
            "edges",knowledge.edges(section,nodes),"reports",reports,"editable",actor.is("teacher")&&!truth(info,"archived"),
            "lessons",lessons);
    }

    @PostMapping("/knowledge/{section}/suggest/{lesson}")
    AiGraphAssistant.Draft suggest(HttpServletRequest request,@PathVariable String section,@PathVariable String lesson) {
        access.section(access.role(request,"teacher"),section,true);
        var row=exists(db.one("SELECT title FROM lessons WHERE id=? AND section_id=? AND state<>'planned'",lesson,section));
        return assistant.suggest(section,lesson,string(row,"title"));
    }

    @PostMapping("/knowledge/{section}/apply/{lesson}")
    @Transactional
    Map<String,Object> apply(HttpServletRequest request,@PathVariable String section,@PathVariable String lesson,
                            @RequestBody Map<String,Object> input) {
        access.section(access.role(request,"teacher"),section,true);
        db.one("SELECT id FROM sections WHERE id=? FOR UPDATE",section);
        exists(db.one("SELECT id FROM lessons WHERE id=? AND section_id=? AND state<>'planned' FOR UPDATE",lesson,section));
        var row=exists(db.one("""
            SELECT COALESCE(d.pages,0) AS pages FROM lessons l LEFT JOIN decks d ON d.id=l.deck_id WHERE l.id=?
            """,lesson));
        int max=((Number)row.get("pages")).intValue();
        if(!(input.get("topics") instanceof List<?> items)||items.isEmpty()||items.size()>8)throw bad("请选择需要导入的知识点");
        var titles=new ArrayList<String>();var seen=new HashSet<String>();
        int imported=0;
        for(var item:items) {
            if(!(item instanceof Map<?,?> raw))throw bad("知识点格式无效");
            var values=new LinkedHashMap<String,Object>();raw.forEach((k,v)->values.put(String.valueOf(k),v));
            String title=required(values,"title",140);int page=integer(values,"page",0,max);
            if(!seen.add(AiKnowledge.normalized(title)))throw bad("知识点不能重复");
            titles.add(title);
            if(db.count("SELECT COUNT(*) FROM lesson_topics WHERE lesson_id=? AND title=?",lesson,title)==0) {
                if(db.count("SELECT COUNT(*) FROM lesson_topics WHERE lesson_id=?",lesson)>=15)throw bad("每课次最多15个知识点");
                db.exec("INSERT INTO lesson_topics(id,lesson_id,title,page_no) VALUES(?,?,?,?)",Db.id(),lesson,title,page);
                imported++;
            }
        }
        var nodes=knowledge.nodes(section,true);
        int links=0;
        if(input.get("edges") instanceof List<?> edges)for(var item:edges) {
            if(!(item instanceof Map<?,?> raw))throw bad("关系格式无效");
            var values=new LinkedHashMap<String,Object>();raw.forEach((k,v)->values.put(String.valueOf(k),v));
            int from=integer(values,"from",0,titles.size()-1),to=integer(values,"to",0,titles.size()-1);
            if(from==to)continue;
            String type=option(values,"relation","related","prerequisite");
            String a=nodes.stream().filter(n->AiKnowledge.normalized(n.title()).equals(AiKnowledge.normalized(titles.get(from)))).findFirst().orElseThrow(Inputs::missing).id();
            String b=nodes.stream().filter(n->AiKnowledge.normalized(n.title()).equals(AiKnowledge.normalized(titles.get(to)))).findFirst().orElseThrow(Inputs::missing).id();
            if("prerequisite".equals(type)&&AiKnowledge.reachable(knowledge.edges(section,nodes),b,a,new HashSet<>()))continue;
            var edge=AiKnowledge.canonical(a,b,type,true);
            db.exec("INSERT INTO ai_knowledge_edges(section_id,from_node,to_node,relation) VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE relation=VALUES(relation)",
                section,edge.from(),edge.to(),type);
            links++;
        }
        return Map.of("imported",imported,"relations",links);
    }

    @PostMapping("/knowledge/{section}/edges")
    @Transactional
    Map<String,Object> addEdge(HttpServletRequest request,@PathVariable String section,@RequestBody Map<String,Object> input) {
        access.section(access.role(request,"teacher"),section,true);
        db.one("SELECT id FROM sections WHERE id=? FOR UPDATE",section);
        var nodes=knowledge.nodes(section,true);
        String from=required(input,"from",36),to=required(input,"to",36),relation=option(input,"relation","related","prerequisite");
        knowledge.node(nodes,from);knowledge.node(nodes,to);
        if(from.equals(to)) throw bad("请选择两个不同知识点");
        var edge=AiKnowledge.canonical(from,to,relation,true);
        if("prerequisite".equals(relation)&&AiKnowledge.reachable(knowledge.edges(section,nodes),to,from,new HashSet<>()))
            throw bad("前置关系不能形成循环");
        db.exec("""
            INSERT INTO ai_knowledge_edges(section_id,from_node,to_node,relation) VALUES(?,?,?,?)
            ON DUPLICATE KEY UPDATE relation=VALUES(relation)
            """,section,edge.from(),edge.to(),edge.relation());
        return Map.of("ok",true);
    }

    @PostMapping("/knowledge/{section}/import-lessons")
    @Transactional
    Map<String,Object> importLessons(HttpServletRequest request,@PathVariable String section) {
        access.section(access.role(request,"teacher"),section,true);
        db.one("SELECT id FROM sections WHERE id=? FOR UPDATE",section);
        var lessons=db.list("""
            SELECT l.id,l.title FROM lessons l WHERE l.section_id=? AND l.state<>'planned'
            AND NOT EXISTS(SELECT 1 FROM lesson_topics t WHERE t.lesson_id=l.id)
            ORDER BY l.held_on,l.id
            """,section);
        int imported=0;
        for(var lesson:lessons) {
            db.one("SELECT id FROM lessons WHERE id=? FOR UPDATE",lesson.get("id"));
            if(db.count("SELECT COUNT(*) FROM lesson_topics WHERE lesson_id=?",lesson.get("id"))>0) continue;
            db.exec("INSERT INTO lesson_topics(id,lesson_id,title,page_no) VALUES(?,?,?,0)",
                Db.id(),lesson.get("id"),lesson.get("title"));
            imported++;
        }
        return Map.of("imported",imported);
    }

    @PostMapping("/knowledge/{section}/edges/remove")
    @Transactional
    Map<String,Object> removeEdge(HttpServletRequest request,@PathVariable String section,@RequestBody Map<String,Object> input) {
        access.section(access.role(request,"teacher"),section,true);
        db.one("SELECT id FROM sections WHERE id=? FOR UPDATE",section);
        var edge=AiKnowledge.canonical(required(input,"from",36),required(input,"to",36),option(input,"relation","related","prerequisite"),true);
        db.exec("DELETE FROM ai_knowledge_edges WHERE section_id=? AND from_node=? AND to_node=? AND relation=?",
            section,edge.from(),edge.to(),edge.relation());
        return Map.of("ok",true);
    }
}
