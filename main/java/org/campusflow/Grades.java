package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/grades")
class Grades {
    private static final WorkbookFiles.SheetType SHEET = new WorkbookFiles.SheetType("成绩","code score","学号 成绩");
    private final Db db;
    private final Access access;

    Grades(Db db,Access access) { this.db=db;this.access=access; }

    private List<Map<String,Object>> rows(String section) {
        return db.list("""
            SELECT p.id,p.code,p.name,g.score,g.published FROM people p JOIN enrollments e ON e.student_id=p.id
            LEFT JOIN grades g ON g.section_id=e.section_id AND g.student_id=p.id WHERE e.section_id=? ORDER BY p.code
            """,section);
    }

    @GetMapping("/{id}")
    List<Map<String,Object>> list(HttpServletRequest req,@PathVariable String id) {
        access.section(access.role(req,"teacher"),id,false);
        return rows(id);
    }

    @GetMapping("/{id}/history")
    List<Map<String,Object>> history(HttpServletRequest req,@PathVariable String id) {
        access.section(access.role(req,"teacher"),id,false);
        return db.list("""
            SELECT c.score_before,c.score_after,c.created,p.name,u.name AS grader FROM grade_changes c
            JOIN people p ON p.id=c.student_id JOIN users u ON u.id=c.actor WHERE c.section_id=?
            ORDER BY c.created DESC,c.id LIMIT 100
            """,id);
    }

    @GetMapping("/{id}/export")
    Object export(HttpServletRequest req,@PathVariable String id) {
        access.section(access.role(req,"teacher"),id,false);
        return WorkbookFiles.download("CampusFlow-grades.xlsx",List.of(SHEET),Map.of("成绩",rows(id)));
    }

    @PostMapping("/{id}/import")
    @Transactional
    Map<String,Object> upload(HttpServletRequest req,@PathVariable String id,@RequestParam MultipartFile file) {
        var actor=access.role(req,"teacher");
        access.section(actor,id,true);
        var grades=WorkbookFiles.read(file,List.of(SHEET));
        for (var row:grades) {
            try {
                String code=required(row.values(),"code",64);
                if (text(row.values(),"score",24).isEmpty()) continue;
                var student=db.one("SELECT p.id FROM people p JOIN enrollments e ON p.id=e.student_id WHERE p.code=? AND e.section_id=?",code,id);
                if(student==null) throw bad("学号不在当前教学班");
                save(id,string(student,"id"),number(row.values(),"score",0,100),actor.id());
            } catch (Problem e) { throw bad("成绩第 "+row.line()+" 行："+e.getMessage()); }
        }
        db.audit(actor.id(),"批量保存成绩草稿",id);
        return Map.of("ok",true);
    }

    @PostMapping("/{id}/person/{student}")
    @Transactional
    Map<String,Object> save(HttpServletRequest req,@PathVariable String id,@PathVariable String student,@RequestBody Map<String,Object> input) {
        var actor=access.role(req,"teacher");
        access.section(actor,id,true);
        access.enrollment(id,student);
        save(id,student,number(input,"score",0,100),actor.id());
        db.audit(actor.id(),"录入成绩草稿",id+" · "+student);
        return Map.of("ok",true);
    }

    private void save(String section,String student,BigDecimal score,String actor) {
        db.one("SELECT id FROM sections WHERE id=? FOR UPDATE",section);
        var prior=db.one("SELECT score FROM grades WHERE section_id=? AND student_id=?",section,student);
        db.exec("INSERT INTO grade_changes(id,section_id,student_id,actor,score_before,score_after) VALUES(?,?,?,?,?,?)",
            Db.id(),section,student,actor,prior==null?null:prior.get("score"),score);
        db.exec("""
            INSERT INTO grades(section_id,student_id,score,published) VALUES(?,?,?,FALSE)
            ON DUPLICATE KEY UPDATE score=VALUES(score),published=FALSE
            """,section,student,score);
    }

    @PostMapping("/{id}/publish")
    @Transactional
    Map<String,Object> publish(HttpServletRequest req,@PathVariable String id) {
        var actor=access.role(req,"teacher");
        access.section(actor,id,true);
        db.one("SELECT id FROM sections WHERE id=? FOR UPDATE",id);
        for(var row:db.list("SELECT student_id,score FROM grades WHERE section_id=? AND published=FALSE",id)) {
            db.exec("""
                INSERT INTO grade_publications(section_id,student_id,score) VALUES(?,?,?)
                ON DUPLICATE KEY UPDATE score=VALUES(score)
                """,id,row.get("student_id"),row.get("score"));
        }
        int updated=db.exec("UPDATE grades SET published=TRUE WHERE section_id=? AND published=FALSE",id);
        if(updated>0) db.notifySection(id,"课程成绩已有更新","#course/"+id+"/work");
        db.audit(actor.id(),"公布课程成绩",id+" · "+updated+" 条");
        return Map.of("published",updated);
    }

    @GetMapping("/{id}/person/{student}")
    Map<String,Object> insights(HttpServletRequest req,@PathVariable String id,@PathVariable String student) {
        access.section(access.role(req,"teacher"),id,false);
        access.enrollment(id,student);
        return Map.of(
            "person",exists(db.one("SELECT name,code,cohort FROM people WHERE id=?",student)),
            "attendance",db.list("""
                SELECT l.title,l.held_on,a.state FROM attendance a JOIN lessons l ON l.id=a.lesson_id
                WHERE l.section_id=? AND a.student_id=? ORDER BY l.held_on DESC
                """,id,student),
            "work",db.list("""
                SELECT a.title,s.state,s.score,s.comment_text FROM assignments a LEFT JOIN submissions s ON s.assignment_id=a.id AND s.student_id=?
                WHERE a.section_id=? ORDER BY a.deadline DESC
                """,student,id),
            "feedback",db.list("""
                SELECT l.title,f.page_no,f.note FROM feedback f JOIN lessons l ON l.id=f.lesson_id WHERE l.section_id=? AND f.student_id=?
                ORDER BY f.created DESC
                """,id,student));
    }
}
