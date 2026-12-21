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
    private final LoginSessions sessions;

    Access(Db db, Remember remember, LoginSessions sessions) { this.db=db; this.remember=remember; this.sessions=sessions; }

    record Actor(String id, String name, String email, String role) {
        boolean is(String expected) { return role.equals(expected); }
    }

    Actor optional(HttpServletRequest request) {
        var school = Schools.current();
        long epoch = Schools.epoch(school);
        if (epoch < 0) return null;
        var binding = sessions.bound(request);
        if (binding != null && (!school.id().equals(binding.account.school()) || epoch != binding.epoch
                || !sessions.isCurrent(binding))) return null;
        var proof = binding == null ? remember.restore(request) : null;
        if (binding == null && proof == null) return null;
        String id = binding == null ? proof.user() : binding.account.id();
        var row = eligible(id);
        if (row == null) return null;
        String stamp = string(row,"password");
        if (binding == null) {
            var identity = new LoginSessions.Identity(LoginSessions.Account.school(id),stamp,epoch);
            binding = sessions.resume(request,identity,proof,() -> allowed(identity));
        }
        if (binding == null || !stamp.equals(binding.stamp) || !sessions.isCurrent(binding)) return null;
        return new Actor(string(row, "id"), string(row, "name"), string(row, "email"), string(row, "role"));
    }

    private Map<String,Object> eligible(String id) {
        return db.one("""
            SELECT id,name,email,role,password FROM users u WHERE id=? AND active=TRUE
            AND (role='admin' OR EXISTS(SELECT 1 FROM people p WHERE p.email=u.email AND p.kind=u.role AND p.archived=FALSE))
            """,id);
    }

    boolean allowed(LoginSessions.Identity identity) {
        var school = Schools.current();
        if (!school.id().equals(identity.account().school()) || Schools.epoch(school) != identity.epoch()) return false;
        var row = eligible(identity.account().id());
        return row != null && identity.stamp().equals(row.get("password"));
    }

    Actor actor(HttpServletRequest request) {
        Actor user = optional(request);
        if (user == null) throw sessions.unauthorized(request,"请登录");
        return user;
    }

    Actor role(HttpServletRequest request, String role) {
        Actor user = actor(request);
        if (!user.is(role)) throw forbidden();
        return user;
    }

    Map<String, Object> profile(Actor user) {
        return db.one("""
            SELECT p.id,p.name,p.code,p.cohort,p.program,c.year_label AS grade
            FROM people p LEFT JOIN cohorts c ON c.name=p.cohort WHERE p.email=? AND p.kind=? AND p.archived=FALSE
            """,user.email(),user.role());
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
