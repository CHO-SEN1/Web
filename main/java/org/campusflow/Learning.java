package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class Learning {
    private final Db db;
    private final Access access;

    Learning(Db db,Access access) { this.db=db;this.access=access; }

    @GetMapping("/topics/{id}")
    Map<String,Object> topics(HttpServletRequest req,@PathVariable String id) {
        var actor=access.actor(req);
        var lesson=access.lesson(actor,id,false);
        boolean student=actor.is("student");
        if(student && "planned".equals(lesson.get("state"))) throw bad("课堂开始后开放知识点反馈");
        var list=student?db.list("""
            SELECT t.*,v.rating,v.note,v.pinned FROM lesson_topics t
            LEFT JOIN topic_votes v ON v.topic_id=t.id AND v.student_id=? WHERE t.lesson_id=? ORDER BY t.page_no,t.title
            """,access.person(actor),id):db.list("""
            SELECT t.*, (SELECT COUNT(*) FROM topic_votes v WHERE v.topic_id=t.id) AS participation,
            (SELECT COUNT(*) FROM topic_votes v WHERE v.topic_id=t.id AND v.rating='got_it') AS got_it,
            (SELECT COUNT(*) FROM topic_votes v WHERE v.topic_id=t.id AND v.rating='unsure') AS unsure,
            (SELECT COUNT(*) FROM topic_votes v WHERE v.topic_id=t.id AND v.rating='practice') AS practice,
            (SELECT COUNT(*) FROM topic_reviews r WHERE r.topic_id=t.id AND r.resolved=FALSE) AS queued
            FROM lesson_topics t WHERE t.lesson_id=? ORDER BY t.page_no,t.title
            """,id);
        return Map.of("lesson",lesson,"topics",list,
            "participants",student?0:db.count("SELECT COUNT(DISTINCT v.student_id) FROM topic_votes v JOIN lesson_topics t ON t.id=v.topic_id WHERE t.lesson_id=?",id),
            "enrolled",student?0:db.count("SELECT COUNT(*) FROM enrollments WHERE section_id=?",lesson.get("section_id")));
    }

    @PostMapping("/topics/{id}")
    @Transactional
    Map<String,Object> topic(HttpServletRequest req,@PathVariable String id,@RequestBody Map<String,Object> input) {
        var lesson=access.lesson(access.actor(req),id,true);
        db.one("SELECT id FROM lessons WHERE id=? FOR UPDATE",id);
        if(db.count("SELECT COUNT(*) FROM lesson_topics WHERE lesson_id=?",id)>=15) throw bad("一堂课最多设置 15 个知识点");
        String title=required(input,"title",140);
        int page=text(input,"page",4).isBlank()?0:integer(input,"page",0,Live.pageCount(lesson));
        db.exec("INSERT INTO lesson_topics(id,lesson_id,title,page_no) VALUES(?,?,?,?)",Db.id(),id,title,page);
        if("ended".equals(lesson.get("state"))) db.notifySection(string(lesson,"section_id"),"可填写课后反馈 · "+lesson.get("title"),"#topics/"+id);
        return Map.of("ok",true);
    }

    @PostMapping("/topics/{id}/vote")
    @Transactional
    Map<String,Object> vote(HttpServletRequest req,@PathVariable String id,@RequestBody Map<String,Object> input) {
        var actor=access.role(req,"student");
        var row=exists(db.one("SELECT * FROM lesson_topics WHERE id=?",id));
        var lesson=access.lesson(actor,string(row,"lesson_id"),false);
        if("planned".equals(lesson.get("state"))) throw bad("老师开始上课后可反馈");
        db.exec("""
            INSERT INTO topic_votes(topic_id,student_id,rating,note,pinned) VALUES(?,?,?,?,?)
            ON DUPLICATE KEY UPDATE rating=VALUES(rating),note=VALUES(note),pinned=VALUES(pinned),updated=CURRENT_TIMESTAMP
            """,id,access.person(actor),option(input,"rating","got_it","unsure","practice"),text(input,"note",360),flag(input,"pinned"));
        return Map.of("ok",true);
    }

    @GetMapping("/topics/{id}/notes")
    List<Map<String,Object>> notes(HttpServletRequest req,@PathVariable String id) {
        var actor=access.role(req,"teacher");
        var row=exists(db.one("SELECT lesson_id FROM lesson_topics WHERE id=?",id));
        access.lesson(actor,string(row,"lesson_id"),false);
        return db.list("SELECT rating,note,updated FROM topic_votes WHERE topic_id=? AND note<>'' ORDER BY updated DESC",id);
    }

    @GetMapping("/study")
    List<Map<String,Object>> study(HttpServletRequest req) {
        var actor=access.role(req,"student");
        var profile=access.profile(actor);
        if(profile==null) return List.of();
        return db.list("""
            SELECT t.*,v.rating,v.note,l.title AS lesson_name,c.title AS course FROM topic_votes v
            JOIN lesson_topics t ON t.id=v.topic_id JOIN lessons l ON l.id=t.lesson_id
            JOIN sections s ON s.id=l.section_id JOIN courses c ON c.id=s.course_id
            JOIN enrollments e ON e.section_id=s.id AND e.student_id=v.student_id WHERE v.student_id=? AND v.pinned=TRUE
            ORDER BY v.updated DESC
            """,profile.get("id"));
    }

    @PostMapping("/topics/{id}/review")
    @Transactional
    Map<String,Object> plan(HttpServletRequest req,@PathVariable String id) {
        var actor=access.role(req,"teacher");
        var row=exists(db.one("SELECT * FROM lesson_topics WHERE id=?",id));
        String source=string(row,"lesson_id");
        var lesson=access.lesson(actor,source,true);
        var next=db.one("SELECT id FROM lessons WHERE section_id=? AND state='planned' AND id<>? ORDER BY held_on LIMIT 1",lesson.get("section_id"),source);
        db.exec("""
            INSERT INTO topic_reviews(topic_id,target_lesson) VALUES(?,?)
            ON DUPLICATE KEY UPDATE target_lesson=VALUES(target_lesson),resolved=FALSE
            """,id,next==null?null:next.get("id"));
        return Map.of("queued",next==null);
    }

    @PostMapping("/topic-review/{id}/done")
    Map<String,Object> done(HttpServletRequest req,@PathVariable String id) {
        var row=exists(db.one("SELECT lesson_id FROM lesson_topics WHERE id=?",id));
        access.lesson(access.role(req,"teacher"),string(row,"lesson_id"),true);
        db.exec("UPDATE topic_reviews SET resolved=TRUE WHERE topic_id=?",id);
        return Map.of("ok",true);
    }

    @PostMapping("/sections/{section}/remind/{person}")
    @Transactional
    Map<String,Object> reminder(HttpServletRequest req,@PathVariable String section,@PathVariable String person,@RequestBody Map<String,Object> values) {
        var actor=access.role(req,"teacher");
        access.section(actor,section,true);access.enrollment(section,person);
        var target=db.one("SELECT u.id FROM users u JOIN people p ON p.email=u.email AND p.kind=u.role WHERE p.id=? AND u.active=TRUE",person);
        if(target==null) throw bad("该学生尚未关联已启用的账号");
        String title=required(values,"title",140),body=required(values,"body",4000);
        String id=Db.id();
        db.exec("INSERT INTO announcements(id,audience,author_id,title,body) VALUES(?,'personal',?,?,?)",id,actor.id(),title,body);
        db.notifyUser(string(target,"id"),title,"#notice/"+id);
        db.audit(actor.id(),"发送教学跟进消息",section+" · "+person);
        return Map.of("ok",true);
    }
}
