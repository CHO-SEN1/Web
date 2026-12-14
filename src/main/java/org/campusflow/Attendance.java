package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/attendance")
class Attendance {
    private final Db db;
    private final Access access;

    Attendance(Db db, Access access) { this.db=db; this.access=access; }

    @GetMapping("/{lesson}")
    Map<String,Object> list(HttpServletRequest req,@PathVariable String lesson) {
        var teacher = access.role(req,"teacher");
        var row = access.lesson(teacher,lesson,false);
        var people = db.list("""
            SELECT p.id,p.name,p.code,a.state,a.reason,a.updated FROM people p JOIN enrollments e ON p.id=e.student_id
            LEFT JOIN attendance a ON a.lesson_id=? AND a.student_id=p.id WHERE e.section_id=? ORDER BY p.code
            """,lesson,row.get("section_id"));
        return Map.of("lesson",row,"roster",people);
    }

    @PostMapping("/{id}/window")
    @Transactional
    Map<String,Object> window(HttpServletRequest req,@PathVariable String id,@RequestBody Map<String,Object> input) {
        var user=access.actor(req);
        var lesson=access.lesson(user,id,true);
        var current=exists(db.one("SELECT state,attendance_until FROM lessons WHERE id=? FOR UPDATE",id));
        if (!"live".equals(current.get("state"))) throw bad("请先开始课堂");
        String action=option(input,"action","open","close");
        long until=0;
        if (action.equals("open")) {
            int minutes=integer(input,"minutes",1,30);
            until=System.currentTimeMillis()+minutes*60_000L;
        } else if (((Number)current.get("attendance_until")).longValue()>0) {
            absent(db,id,string(lesson,"section_id"));
        }
        db.exec("UPDATE lessons SET attendance_until=? WHERE id=?",until,id);
        db.audit(user.id(),action.equals("open")?"开放签到":"结束签到",id);
        return Map.of("until",until);
    }

    @PostMapping("/{id}/sign")
    @Transactional
    Map<String,Object> sign(HttpServletRequest req,@PathVariable String id) {
        var user=access.role(req,"student");
        var lesson=access.lesson(user,id,false);
        var current=exists(db.one("SELECT state,attendance_until FROM lessons WHERE id=? FOR UPDATE",id));
        if (!"live".equals(current.get("state")) || ((Number)current.get("attendance_until")).longValue()<System.currentTimeMillis()) {
            throw bad("签到尚未开放或已结束");
        }
        String student=access.person(user);
        var existing=db.one("SELECT state FROM attendance WHERE lesson_id=? AND student_id=?",id,student);
        if (existing==null || "absent".equals(existing.get("state"))) set(db,id,student,"present","学生签到");
        return Map.of("state",existing!=null && "excused".equals(existing.get("state"))?"excused":"present");
    }

    @PostMapping("/{id}/person/{student}")
    @Transactional
    Map<String,Object> correct(HttpServletRequest req,@PathVariable String id,@PathVariable String student,@RequestBody Map<String,Object> values) {
        var user=access.actor(req);
        var lesson=access.lesson(user,id,true);
        access.enrollment(string(lesson,"section_id"),student);
        String state=option(values,"state","present","late","absent","excused");
        String reason=required(values,"reason",500);
        set(db,id,student,state,reason);
        db.audit(user.id(),"修正考勤",id+" · "+student+" · "+state);
        return Map.of("ok",true);
    }

    static void set(Db db,String lesson,String student,String state,String reason) {
        db.exec("""
            INSERT INTO attendance(lesson_id,student_id,state,reason) VALUES(?,?,?,?)
            ON DUPLICATE KEY UPDATE state=VALUES(state),reason=VALUES(reason),updated=CURRENT_TIMESTAMP
            """,lesson,student,state,reason);
    }

    static void absent(Db db,String lesson,String section) {
        db.exec("""
            INSERT INTO attendance(lesson_id,student_id,state,reason)
            SELECT ?,e.student_id,'absent','签到结束时未签到' FROM enrollments e JOIN people p ON e.student_id=p.id
            WHERE e.section_id=? AND p.archived=FALSE AND NOT EXISTS(SELECT 1 FROM attendance a WHERE a.lesson_id=? AND a.student_id=e.student_id)
            """,lesson,section,lesson);
    }
}
