package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
final class Access {
    static final String SECTIONS = """
        SELECT s.*,c.title,c.code AS course_code,c.description,t.name AS term,t.begins,t.ends,p.name AS teacher
        FROM sections s JOIN courses c ON c.id=s.course_id JOIN terms t ON t.id=s.term_id
        JOIN people p ON p.id=s.teacher_id
        """;
    private final Db db;
    private final Remember remember;

    Access(Db db, Remember remember) { this.db = db; this.remember = remember; }

    record Actor(String id, String name, String email, String role) {
        boolean is(String expected) { return role.equals(expected); }
    }

    Actor optional(HttpServletRequest request) {
        var session = request.getSession(false);
        if (Platform.hasSession(request)) return null;
        var school = Schools.current();
        long epoch = Schools.epoch(school);
        if (epoch < 0) return null;
        Object id = session == null ? null : session.getAttribute("user");
        if (id != null && (!school.id().equals(session.getAttribute(Schools.SESSION_KEY))
            || !Long.valueOf(epoch).equals(session.getAttribute(Schools.EPOCH_KEY)))) return null;
        boolean restoring = id == null;
        if (restoring) id = remember.restore(request);
        if (id == null) return null;
        var row = db.one("""
            SELECT id,name,email,role,password FROM users u WHERE id=? AND active=TRUE
            AND (role='admin' OR EXISTS(SELECT 1 FROM people p WHERE p.email=u.email AND p.kind=u.role AND p.archived=FALSE))
            """,id);
        if (row == null || (!restoring && !java.util.Objects.equals(row.get("password"), session.getAttribute("authStamp")))) return null;
        if (restoring) {
            session = request.getSession();
            request.changeSessionId();
            session.setAttribute("user", id);
            session.setAttribute(Schools.SESSION_KEY,school.id());
            session.setAttribute(Schools.EPOCH_KEY,epoch);
            session.setAttribute("authStamp", row.get("password"));
        }
        return new Actor(string(row, "id"), string(row, "name"), string(row, "email"), string(row, "role"));
    }

    Actor actor(HttpServletRequest request) {
        Actor user = optional(request);
        if (user == null) throw new Problem(HttpStatus.UNAUTHORIZED, "请登录");
        return user;
    }

    Actor role(HttpServletRequest request, String role) {
        Actor user = actor(request);
        if (!user.is(role)) throw forbidden();
        return user;
    }

    Map<String, Object> profile(Actor user) {
        return db.one("SELECT id,name,code,cohort,program FROM people WHERE email=? AND kind=? AND archived=FALSE",
            user.email(), user.role());
    }

    String person(Actor user) {
        var profile = profile(user);
        if (profile == null) throw new Problem(HttpStatus.FORBIDDEN, "请先联系管理员关联教务档案");
        return string(profile, "id");
    }

    List<Map<String, Object>> sections(Actor user) {
        var p = profile(user);
        if (user.is("admin")) return db.list(SECTIONS + " ORDER BY t.begins DESC,s.code");
        if (p == null) return List.of();
        String relation = user.is("teacher") ? "s.teacher_id=?" :
            "EXISTS(SELECT 1 FROM enrollments e WHERE e.section_id=s.id AND e.student_id=?)";
        return db.list(SECTIONS + " WHERE " + relation + " ORDER BY s.archived,t.begins DESC,s.weekday,s.starts", p.get("id"));
    }

    Map<String, Object> section(Actor user, String id, boolean write) {
        var data = exists(db.one(SECTIONS + " WHERE s.id=?", id));
        if (user.is("admin") && !write) return data;
        String person = person(user);
        if (write && (truth(data, "archived") || !user.is("teacher"))) throw forbidden();
        boolean permitted = user.is("teacher") ? person.equals(string(data, "teacher_id")) :
            db.count("SELECT COUNT(*) FROM enrollments WHERE section_id=? AND student_id=?", id, person) > 0;
        if (!permitted) throw forbidden();
        return data;
    }

    void enrollment(String section, String student) {
        exists(db.one("SELECT student_id FROM enrollments WHERE section_id=? AND student_id=?", section, student));
    }

    Map<String, Object> lesson(Actor user, String lesson, boolean write) {
        var row = exists(db.one("""
            SELECT l.*,d.name AS deck_name,d.pages,s.code AS section_code,c.title AS course_title
            FROM lessons l JOIN sections s ON s.id=l.section_id JOIN courses c ON c.id=s.course_id
            LEFT JOIN decks d ON d.id=l.deck_id WHERE l.id=?
            """, lesson));
        if (user.is("teacher")) {
            var p=profile(user);
            if(p!=null && db.count("""
                SELECT COUNT(*) FROM schedule_changes ch JOIN sections s ON s.id=ch.section_id
                WHERE ch.section_id=? AND ch.held_on=? AND ch.teacher_id=? AND s.archived=FALSE
                """,row.get("section_id"),row.get("held_on"),p.get("id"))>0) return row;
        }
        section(user, string(row, "section_id"), write);
        return row;
    }
}
