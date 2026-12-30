package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
class Admin {
    private final Db db;
    private final Access access;
    private final Catalog catalog;
    private final AccountCredentials credentials;

    Admin(Db db, Access access, Catalog catalog, AccountCredentials credentials) {
        this.db = db;
        this.access = access;
        this.catalog = catalog;
        this.credentials = credentials;
    }

    @GetMapping
    Map<String, Object> data(HttpServletRequest request) {
        access.role(request, "admin");
        return Map.of(
            "users", db.list("""
                SELECT u.id,u.name,u.role,u.active,n.username,p.code,p.name AS profile_name,
                  CASE WHEN s.verified_email IS NULL THEN FALSE ELSE TRUE END AS email_bound
                FROM users u LEFT JOIN school_logins n ON n.user_id=u.id
                LEFT JOIN account_security s ON s.user_id=u.id
                LEFT JOIN people p ON p.email=u.email AND p.kind=u.role AND p.archived=FALSE ORDER BY u.created DESC
                """),
            "people", db.list("""
                SELECT p.*,u.id AS linked_user FROM people p LEFT JOIN users u ON u.email=p.email AND u.role=p.kind
                ORDER BY p.archived,p.kind,p.code
                """),
            "terms", db.list("SELECT * FROM terms ORDER BY begins DESC"),
            "courses", db.list("SELECT * FROM courses ORDER BY archived,code"),
            "sections", db.list(Access.SECTIONS + " ORDER BY s.archived,t.begins DESC,s.code"),
            "audit", db.list("SELECT a.*,u.name AS operator FROM audit a LEFT JOIN users u ON u.id=a.actor ORDER BY a.created DESC,a.id LIMIT 100"),
            "requests", db.list("""
                SELECT r.*,u.name,u.email FROM requests r JOIN users u ON r.user_id=u.id
                WHERE r.kind='roster' ORDER BY r.created DESC
                """));
    }

    @PostMapping("/users/{id}")
    @Transactional
    Map<String, Object> role(HttpServletRequest request, @PathVariable String id, @RequestBody Map<String, Object> input) {
        var actor = access.role(request, "admin");
        var user = exists(db.one("SELECT role,active FROM users WHERE id=? FOR UPDATE", id));
        if ("admin".equals(user.get("role"))) throw bad("请联系平台管理员管理学校管理员账号");
        boolean active = flag(input,"active");
        db.exec("UPDATE users SET active=? WHERE id=?",active,id);
        if (!active) {
            db.exec("DELETE FROM remember_tokens WHERE user_id=?",id);
            db.exec("DELETE FROM account_codes WHERE user_id=?",id);
        }
        db.audit(actor.id(),"调整账号",id+" · "+(active?"启用":"停用"));
        return Map.of("id",id);
    }

    @PostMapping("/users/{id}/reset")
    @Transactional
    AccountCredentials.Initial reset(HttpServletRequest request,@PathVariable String id,@RequestBody Map<String,Object> input) {
        var actor = access.role(request,"admin");
        if (!flag(input,"verified")) throw bad("请先核对申请人身份");
        var user = exists(db.one("""
            SELECT u.id,p.code,p.name,u.role FROM users u
            JOIN people p ON p.email=u.email AND p.kind=u.role AND p.archived=FALSE
            WHERE u.id=? AND u.active=TRUE AND u.role IN ('student','teacher') FOR UPDATE
            """,id));
        String temporary = AccountCredentials.temporary("cf");
        credentials.replace(id,Auth.password(temporary),true);
        db.audit(actor.id(),"重置师生初始密码",id);
        return new AccountCredentials.Initial(string(user,"role"),string(user,"code"),string(user,"name"),temporary);
    }

    @PostMapping("/catalog/{entity}")
    @Transactional
    Map<String, Object> save(HttpServletRequest request, @PathVariable String entity, @RequestBody Map<String, Object> input) {
        var actor = access.role(request, "admin");
        String id = catalog.save(entity, text(input, "id", 36), input);
        db.audit(actor.id(), "保存教务资料", entity + " · " + id);
        if ("people".equals(entity)) {
            var person = exists(db.one("SELECT * FROM people WHERE id=?",id));
            var initial = credentials.open(person,text(input,"initials",32));
            if (initial != null) return Map.of("id",id,"account",initial);
        }
        return Map.of("id",id);
    }

    @PostMapping("/catalog/{entity}/{id}/archive")
    @Transactional
    Map<String, Object> archive(HttpServletRequest request, @PathVariable String entity, @PathVariable String id,
            @RequestBody Map<String, Object> input) {
        var actor = access.role(request, "admin");
        boolean archived = flag(input, "archived");
        catalog.archive(entity, id, archived);
        db.audit(actor.id(), archived ? "归档教务资料" : "恢复教务资料", entity + " · " + id);
        return Map.of("ok", true);
    }

    @GetMapping("/roster/{section}")
    List<Map<String, Object>> roster(HttpServletRequest request, @PathVariable String section) {
        access.role(request, "admin");
        return db.list("SELECT p.* FROM people p JOIN enrollments e ON p.id=e.student_id WHERE e.section_id=? ORDER BY p.code", section);
    }

    @PostMapping("/roster/{section}")
    @Transactional
    Map<String, Object> roster(HttpServletRequest request, @PathVariable String section, @RequestBody Map<String, Object> input) {
        var actor = access.role(request, "admin");
        String action = option(input, "action", "add", "remove", "cohort", "transfer");
        String student = text(input, "student_id", 36);
        int changed;
        if (action.equals("cohort")) {
            changed = 0;
            for (var row : db.list("SELECT id FROM people WHERE cohort=? AND kind='student' AND archived=FALSE", required(input,"cohort",100))) {
                if (catalog.enroll(section, string(row, "id"))) changed++;
            }
        } else {
            if (student.isEmpty()) throw bad("请选择学生");
            changed = switch (action) {
                case "add" -> catalog.enroll(section, student) ? 1 : 0;
                case "remove" -> db.exec("DELETE FROM enrollments WHERE section_id=? AND student_id=?", section, student);
                case "transfer" -> {
                    access.enrollment(section, student);
                    String to = required(input, "target", 36);
                    if (section.equals(to)) throw bad("请选择另一个教学班");
                    db.exec("DELETE FROM enrollments WHERE section_id=? AND student_id=?", section, student);
                    catalog.enroll(to, student);
                    yield 1;
                }
                default -> throw bad("无效操作");
            };
        }
        db.audit(actor.id(), "更新选课名单", section + " · " + action + " · " + changed);
        return Map.of("changed", changed);
    }

    @PostMapping("/announcement")
    @Transactional
    Map<String, Object> announce(HttpServletRequest request, @RequestBody Map<String, Object> values) {
        var actor = access.role(request, "admin");
        String audience = option(values, "audience", "all", "student", "teacher", "cohort", "year");
        String group = Set.of("cohort","year").contains(audience) ? required(values, "cohort", 100) : "";
        String title = required(values, "title", 140), body = required(values, "body", 4000);
        String id = Db.id();
        db.exec("INSERT INTO announcements(id,audience,author_id,title,body) VALUES(?,?,?,?,?)",
            id, audience, actor.id(), title, body);
        String filter = switch (audience) {
            case "all" -> "TRUE";
            case "cohort" -> "EXISTS(SELECT 1 FROM people p WHERE p.email=users.email AND p.kind='student' AND users.role='student' AND p.cohort=?)";
            case "year" -> "EXISTS(SELECT 1 FROM people p JOIN cohorts c ON c.name=p.cohort WHERE p.email=users.email AND p.kind='student' AND users.role='student' AND c.year_label=?)";
            default -> "role=?";
        };
        String sql = "INSERT INTO notifications(id,user_id,title,link) SELECT UUID(),id,?,? FROM users WHERE active=TRUE AND " + filter;
        if (audience.equals("all")) db.exec(sql, title, "#notice/" + id);
        else db.exec(sql, title, "#notice/" + id, Set.of("cohort","year").contains(audience) ? group : audience);
        db.audit(actor.id(), "发布通知", title);
        return Map.of("id", id);
    }

    @PostMapping("/request/{id}")
    @Transactional
    Map<String, Object> request(HttpServletRequest request, @PathVariable String id, @RequestBody Map<String, Object> values) {
        var actor = access.role(request, "admin");
        var row = exists(db.one("SELECT * FROM requests WHERE id=? AND kind='roster' FOR UPDATE", id));
        String state = option(values, "state", "approved", "rejected");
        String note = required(values, "answer", 700);
        if (!"pending".equals(row.get("state"))) throw bad("申请已处理");
        db.exec("UPDATE requests SET state=?,answer=? WHERE id=?", state,note,id);
        db.notifyUser(string(row,"user_id"), "名单纠错申请有更新", "#requests");
        db.audit(actor.id(), "处理名单纠错", id + " · " + state);
        return Map.of("ok", true);
    }
}
