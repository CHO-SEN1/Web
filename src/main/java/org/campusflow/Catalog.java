package org.campusflow;

import static org.campusflow.Inputs.*;

import java.time.LocalTime;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
class Catalog {
    private final Db db;
    Catalog(Db db) { this.db = db; }

    String save(String entity, String id, Map<String, ?> values) {
        String key = id.isEmpty() ? Db.id() : id;
        switch (entity) {
            case "people" -> {
                String kind = option(values, "kind", "teacher", "student");
                String code = required(values, "code", 64);
                String name = required(values, "name", 80);
                String email = text(values,"email",254);
                if (!email.isEmpty()) email = Auth.email(email);
                else email = AccountCredentials.internalEmail(key);
                String cohort = text(values, "cohort", 100);
                String program = text(values, "program", 100);
                if (id.isEmpty()) {
                    db.exec("INSERT INTO people(id,kind,code,name,email,cohort,program) VALUES(?,?,?,?,?,?,?)",
                        key, kind, code, name, email, cohort, program);
                } else {
                    var person = exists(db.one("SELECT * FROM people WHERE id=?", id));
                    if (!kind.equals(person.get("kind"))) throw bad("师生档案类型固定，请核对档案");
                    db.exec("UPDATE people SET code=?,name=?,cohort=?,program=? WHERE id=?",code,name,cohort,program,key);
                    db.exec("UPDATE users SET name=? WHERE email=? AND role=?",name,person.get("email"),kind);
                }
            }
            case "terms" -> {
                var begins = date(values, "begins");
                var ends = date(values, "ends");
                if (begins.isAfter(ends)) throw bad("学期结束日期不能早于开始日期");
                String name = required(values, "name", 100);
                if (id.isEmpty()) db.exec("INSERT INTO terms(id,name,begins,ends) VALUES(?,?,?,?)", key, name, begins, ends);
                else db.exec("UPDATE terms SET name=?,begins=?,ends=? WHERE id=?", name,begins,ends,key);
            }
            case "courses" -> {
                String code = required(values, "code", 64);
                String title = required(values, "title", 120);
                String description = text(values, "description", 2000);
                if (id.isEmpty()) db.exec("INSERT INTO courses(id,code,title,description) VALUES(?,?,?,?)", key,code,title,description);
                else db.exec("UPDATE courses SET code=?,title=?,description=? WHERE id=?", code,title,description,key);
            }
            case "sections" -> saveSection(key, id.isEmpty(), values);
            default -> throw missing();
        }
        return key;
    }

    private void saveSection(String id, boolean create, Map<String, ?> values) {
        String course = required(values, "course_id", 36);
        String term = required(values, "term_id", 36);
        String teacher = required(values, "teacher_id", 36);
        String code = required(values, "code", 64);
        String cohort = text(values, "cohort", 100);
        int weekday = integer(values, "weekday", 1, 7);
        LocalTime starts = time(values, "starts"), finishes = time(values, "finishes");
        String room = required(values, "room", 100);
        if (!starts.isBefore(finishes)) throw bad("下课时间必须晚于上课时间");
        exists(db.one("SELECT id FROM courses WHERE id=? AND archived=FALSE", course));
        exists(db.one("SELECT id FROM terms WHERE id=? FOR UPDATE", term));
        exists(db.one("SELECT id FROM people WHERE id=? AND kind='teacher' AND archived=FALSE", teacher));
        var conflict = db.one("""
            SELECT code,room,cohort,(SELECT p.name FROM people p WHERE p.id=sections.teacher_id) AS staff
            FROM sections WHERE term_id=? AND weekday=? AND archived=FALSE AND id<>?
            AND starts<? AND finishes>?
            AND (teacher_id=? OR room=? OR (cohort<>'' AND cohort=?)
              OR EXISTS(SELECT 1 FROM enrollments a JOIN enrollments b ON b.student_id=a.student_id
                WHERE a.section_id=sections.id AND b.section_id=?))
            """, term, weekday, id, finishes, starts, teacher, room, cohort, id);
        if (conflict != null) throw bad("排课冲突："+conflict.get("code")+" · "+conflict.get("staff")+" · "+conflict.get("room")+" · "+conflict.get("cohort"));
        if (create) {
            db.exec("INSERT INTO sections(id,course_id,term_id,code,teacher_id,cohort,weekday,starts,finishes,room) VALUES(?,?,?,?,?,?,?,?,?,?)",
                id, course, term, code, teacher, cohort, weekday, starts, finishes, room);
        } else {
            var previous = exists(db.one("SELECT * FROM sections WHERE id=?", id));
            db.exec("UPDATE sections SET course_id=?,term_id=?,code=?,teacher_id=?,cohort=?,weekday=?,starts=?,finishes=?,room=? WHERE id=?",
                course, term, code, teacher, cohort, weekday, starts, finishes, room, id);
            if (!starts.equals(LocalTime.parse(string(previous, "starts"))) || !room.equals(previous.get("room"))
                    || weekday != ((Number) previous.get("weekday")).intValue() || !teacher.equals(previous.get("teacher_id"))
                    || !finishes.equals(LocalTime.parse(string(previous, "finishes")))) {
                db.notifySection(id, "教学班 " + code + " 的上课安排有更新", "#course/" + id);
            }
        }
    }

    boolean enroll(String section, String student) {
        var target = exists(db.one("SELECT * FROM sections WHERE id=? AND archived=FALSE", section));
        exists(db.one("SELECT id FROM people WHERE id=? AND kind='student' AND archived=FALSE FOR UPDATE", student));
        if (db.one("SELECT student_id FROM enrollments WHERE section_id=? AND student_id=?", section, student) != null) return false;
        var conflict = db.one("""
            SELECT s.code FROM enrollments e JOIN sections s ON s.id=e.section_id
            WHERE e.student_id=? AND s.archived=FALSE AND s.term_id=? AND s.weekday=?
            AND s.starts<? AND s.finishes>?
            """, student, target.get("term_id"), target.get("weekday"), target.get("finishes"), target.get("starts"));
        if (conflict != null) throw bad("学生与教学班 " + conflict.get("code") + " 的上课时间冲突");
        db.exec("INSERT INTO enrollments(section_id,student_id) VALUES(?,?)", section, student);
        return true;
    }

    void archive(String entity, String id, boolean archived) {
        switch (entity) {
            case "people" -> {
                var person = exists(db.one("SELECT * FROM people WHERE id=?", id));
                if (archived && "teacher".equals(person.get("kind"))
                        && db.count("SELECT COUNT(*) FROM sections WHERE teacher_id=? AND archived=FALSE", id) > 0) {
                    throw bad("先为该教师的教学班调整任课老师");
                }
                db.exec("UPDATE people SET archived=? WHERE id=?", archived, id);
            }
            case "courses" -> {
                if (archived && db.count("SELECT COUNT(*) FROM sections WHERE course_id=? AND archived=FALSE", id) > 0) {
                    throw bad("先归档该课程下的教学班");
                }
                db.exec("UPDATE courses SET archived=? WHERE id=?", archived, id);
            }
            case "sections" -> {
                var section = exists(db.one("SELECT * FROM sections WHERE id=?", id));
                if (!archived) saveSection(id, false, section);
                if (archived && db.count("SELECT COUNT(*) FROM lessons WHERE section_id=? AND state='live'", id) > 0) {
                    throw bad("请先结束该教学班正在进行的课堂");
                }
                db.exec("UPDATE sections SET archived=? WHERE id=?", archived, id);
            }
            default -> throw missing();
        }
    }
}
