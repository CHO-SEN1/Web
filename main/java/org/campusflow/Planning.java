package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/planning")
class Planning {
    static final String CHANGES = """
        SELECT ch.*,s.code,s.term_id,s.course_id,s.teacher_id AS regular_teacher,
          c.title,p.name AS teacher,s.cohort,
          (SELECT l.id FROM lessons l WHERE l.section_id=s.id AND l.held_on=ch.held_on ORDER BY l.held_on,l.id LIMIT 1) AS lesson_id
        FROM schedule_changes ch JOIN sections s ON s.id=ch.section_id
        JOIN courses c ON c.id=s.course_id JOIN people p ON p.id=ch.teacher_id
        """;
    private final Db db;
    private final Access access;

    Planning(Db db,Access access) { this.db=db;this.access=access; }

    @GetMapping
    Map<String,Object> data(HttpServletRequest req) {
        access.role(req,"admin");
        return Map.of("cohorts",db.list("SELECT * FROM cohorts ORDER BY year_label,name"),
            "classrooms",db.list("SELECT * FROM classrooms ORDER BY name"),
            "periods",db.list("SELECT * FROM periods ORDER BY starts"),
            "currentTerm",db.list("SELECT setting_value FROM app_settings WHERE name='current_term'"),
            "changes",db.list(CHANGES+" ORDER BY ch.held_on DESC,ch.starts LIMIT 100"),
            "observedCohorts",db.list("SELECT DISTINCT cohort FROM people WHERE cohort<>'' ORDER BY cohort"),
            "observedRooms",db.list("SELECT DISTINCT room FROM sections ORDER BY room"));
    }

    @PostMapping("/current")
    @Transactional
    Map<String,Object> current(HttpServletRequest req,@RequestBody Map<String,Object> input) {
        var actor=access.role(req,"admin");
        String term=required(input,"term",36);
        var info=exists(db.one("SELECT name FROM terms WHERE id=?",term));
        db.exec("INSERT INTO app_settings(name,setting_value) VALUES('current_term',?) ON DUPLICATE KEY UPDATE setting_value=VALUES(setting_value)",term);
        db.audit(actor.id(),"设置当前学期",string(info,"name"));
        return Map.of("id",term);
    }

    @PostMapping("/base/{entity}")
    @Transactional
    Map<String,Object> bases(HttpServletRequest req,@PathVariable String entity,@RequestBody Map<String,Object> input) {
        var actor=access.role(req,"admin");
        String id=text(input,"id",36),name=required(input,"name",entity.equals("periods")?60:100);
        boolean create=id.isEmpty();
        if(create)id=Db.id();
        switch(entity){
            case "cohorts" -> {
                String year=text(input,"year",20);
                if(create)db.exec("INSERT INTO cohorts(id,name,year_label) VALUES(?,?,?)",id,name,year);
                else{
                    String previous=string(exists(db.one("SELECT name FROM cohorts WHERE id=?",id)),"name");
                    db.exec("UPDATE cohorts SET name=?,year_label=? WHERE id=?",name,year,id);
                    if(!previous.equals(name)) {
                        db.exec("UPDATE people SET cohort=? WHERE cohort=?",name,previous);
                        db.exec("UPDATE sections SET cohort=? WHERE cohort=?",name,previous);
                    }
                }
            }
            case "classrooms" -> {
                String location=text(input,"location",120);
                if(create)db.exec("INSERT INTO classrooms(id,name,location) VALUES(?,?,?)",id,name,location);
                else{
                    String previous=string(exists(db.one("SELECT name FROM classrooms WHERE id=?",id)),"name");
                    db.exec("UPDATE classrooms SET name=?,location=? WHERE id=?",name,location,id);
                    if(!previous.equals(name)){
                        db.exec("UPDATE sections SET room=? WHERE room=?",name,previous);
                        db.exec("UPDATE schedule_changes SET room=? WHERE room=?",name,previous);
                    }
                }
            }
            case "periods" -> {
                var starts=time(input,"starts");var finishes=time(input,"finishes");
                if(!starts.isBefore(finishes))throw bad("结束时间须晚于开始时间");
                if(create)db.exec("INSERT INTO periods(id,name,starts,finishes) VALUES(?,?,?,?)",id,name,starts,finishes);
                else db.exec("UPDATE periods SET name=?,starts=?,finishes=? WHERE id=?",name,starts,finishes,id);
            }
            default -> throw missing();
        }
        db.audit(actor.id(),"更新教务基础资料",entity+" · "+name);
        return Map.of("id",id);
    }

    @PostMapping("/changes")
    @Transactional
    Map<String,Object> move(HttpServletRequest req,@RequestBody Map<String,Object> input) {
        var actor=access.role(req,"admin");
        String section=required(input,"section",36);
        var s=access.section(actor,section,false);
        if(truth(s,"archived"))throw bad("已归档教学班不可调课");
        db.one("SELECT id FROM terms WHERE id=? FOR UPDATE",s.get("term_id"));
        LocalDate from=date(input,"original_on"),to=date(input,"held_on");
        var first=LocalDate.parse(string(s,"begins"));var last=LocalDate.parse(string(s,"ends"));
        if(from.isBefore(first)||from.isAfter(last)||to.isBefore(first)||to.isAfter(last))throw bad("调课日期须在学期内");
        if(from.getDayOfWeek().getValue()!=((Number)s.get("weekday")).intValue())throw bad("原日期没有该教学班的排课");
        String teacher=text(input,"teacher_id",36);
        if(teacher.isBlank())teacher=string(s,"teacher_id");
        exists(db.one("SELECT id FROM people WHERE id=? AND kind='teacher' AND archived=FALSE",teacher));
        var starts=time(input,"starts");var finishes=time(input,"finishes");
        if(!starts.isBefore(finishes))throw bad("结束时间须晚于开始时间");
        String room=required(input,"room",100),reason=required(input,"reason",500);
        var other=db.one("""
            SELECT s.code,p.name AS staff,s.room,s.cohort FROM sections s JOIN people p ON p.id=s.teacher_id
            WHERE s.id<>? AND s.term_id=? AND s.weekday=? AND s.archived=FALSE AND s.starts<? AND s.finishes>?
            AND NOT EXISTS(SELECT 1 FROM schedule_changes ch WHERE ch.section_id=s.id AND ch.original_on=?)
            AND (s.teacher_id=? OR s.room=? OR (s.cohort<>'' AND s.cohort=?) OR
              EXISTS(SELECT 1 FROM enrollments e JOIN enrollments b ON b.student_id=e.student_id WHERE e.section_id=s.id AND b.section_id=?))
            """,section,s.get("term_id"),to.getDayOfWeek().getValue(),finishes,starts,to,teacher,room,s.get("cohort"),section);
        if(other==null)other=db.one("""
            SELECT s.code,p.name AS staff,ch.room,s.cohort FROM schedule_changes ch JOIN sections s ON s.id=ch.section_id
            JOIN people p ON p.id=ch.teacher_id
            WHERE ch.held_on=? AND ch.starts<? AND ch.finishes>? AND NOT (ch.section_id=? AND ch.original_on=?)
            AND (ch.teacher_id=? OR ch.room=? OR (s.cohort<>'' AND s.cohort=?) OR
             EXISTS(SELECT 1 FROM enrollments e JOIN enrollments b ON b.student_id=e.student_id WHERE e.section_id=s.id AND b.section_id=?))
            """,to,finishes,starts,section,from,teacher,room,s.get("cohort"),section);
        if(other!=null)throw bad("调课冲突：" + other.get("code")+" · "+other.get("staff")+" · "+other.get("room")+" · "+other.get("cohort"));
        var old=db.one("SELECT id,held_on FROM schedule_changes WHERE section_id=? AND original_on=?",section,from);
        LocalDate current=old==null?from:LocalDate.parse(string(old,"held_on"));
        if(db.count("SELECT COUNT(*) FROM lessons WHERE section_id=? AND held_on=? AND state<>'planned'",section,current)>0)throw bad("该课次已经开课或结束");
        if(!from.equals(to)&&to.getDayOfWeek().getValue()==((Number)s.get("weekday")).intValue()
            && db.one("SELECT id FROM schedule_changes WHERE section_id=? AND original_on=?",section,to)==null)throw bad("新日期已有该教学班的固定课程");
        db.exec("""
            INSERT INTO schedule_changes(id,section_id,original_on,held_on,starts,finishes,room,teacher_id,reason) VALUES(?,?,?,?,?,?,?,?,?)
            ON DUPLICATE KEY UPDATE held_on=VALUES(held_on),starts=VALUES(starts),finishes=VALUES(finishes),room=VALUES(room),teacher_id=VALUES(teacher_id),reason=VALUES(reason)
            """,Db.id(),section,from,to,starts,finishes,room,teacher,reason);
        db.exec("UPDATE lessons SET held_on=? WHERE section_id=? AND held_on=? AND state='planned'",to,section,current);
        db.notifySection(section,"调课通知 · "+s.get("title"),"#schedule");
        var teacherAccount=db.one("""
            SELECT u.id FROM people p JOIN users u ON u.email=p.email WHERE p.id=? AND u.active=TRUE AND u.role='teacher'
            """,teacher);
        if(teacherAccount!=null)db.notifyUser(string(teacherAccount,"id"),"授课安排变更 · "+s.get("title"),"#schedule");
        db.audit(actor.id(),"调课 / 代课",s.get("code")+" · "+from+" 至 "+to+" · "+room);
        return Map.of("ok",true);
    }

    static List<Map<String,Object>> forUser(Db db,Access access,Access.Actor actor) {
        if(actor.is("admin"))return List.of();
        var profile=access.profile(actor);
        if(profile==null)return List.of();
        if(actor.is("teacher"))return db.list(CHANGES+ " WHERE (ch.teacher_id=? OR s.teacher_id=?) AND s.archived=FALSE",
            profile.get("id"),profile.get("id"));
        return db.list(CHANGES+" JOIN enrollments e ON e.section_id=s.id WHERE e.student_id=? AND s.archived=FALSE",profile.get("id"));
    }
}
