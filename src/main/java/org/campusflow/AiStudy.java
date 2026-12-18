package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ai")
class AiStudy {
    private final Db db;
    private final Access access;
    private final AiKnowledge knowledge;
    private final AiStudyAnalysis analysis;

    AiStudy(Db db,Access access,AiKnowledge knowledge,AiStudyAnalysis analysis) {
        this.db=db;this.access=access;this.knowledge=knowledge;this.analysis=analysis;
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
        return Map.of("section",Map.of("id",section,"title",info.get("title")),"nodes",nodes,
            "edges",knowledge.edges(section,nodes),"reports",reports,"editable",actor.is("teacher")&&!truth(info,"archived"));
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
