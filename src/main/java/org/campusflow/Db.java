package org.campusflow;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
final class Db {
    static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private final JdbcTemplate jdbc;

    Db(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    static String id() { return UUID.randomUUID().toString(); }
    static LocalDate today() { return LocalDate.now(SHANGHAI); }
    static LocalDateTime now() { return LocalDateTime.now(SHANGHAI); }

    List<Map<String, Object>> list(String sql, Object... args) { return jdbc.queryForList(SchoolSql.scoped(sql),args); }
    Map<String, Object> one(String sql, Object... args) { return list(sql, args).stream().findFirst().orElse(null); }
    int exec(String sql, Object... args) { return jdbc.update(SchoolSql.scoped(sql),args); }
    int count(String sql, Object... args) { return jdbc.queryForObject(SchoolSql.scoped(sql),Integer.class,args); }

    void audit(String actor, String action, String detail) {
        exec("INSERT INTO audit(id,actor,action,detail) VALUES(?,?,?,?)", id(), actor, action, detail);
    }

    void notifyUser(String user, String title, String link) {
        exec("INSERT INTO notifications(id,user_id,title,link) VALUES(?,?,?,?)", id(), user, title, link);
    }

    void notifySection(String section, String title, String link) {
        exec("""
            INSERT INTO notifications(id,user_id,title,link)
            SELECT UUID(),u.id,?,? FROM enrollments e
            JOIN people p ON p.id=e.student_id JOIN users u ON u.email=p.email
            WHERE e.section_id=? AND u.role='student' AND u.active=TRUE AND p.archived=FALSE
            """, title, link, section);
    }
}
