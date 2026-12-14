package org.campusflow;

import static org.campusflow.Inputs.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/admin/import")
class Imports {
    private static final List<WorkbookFiles.SheetType> TYPES = List.of(
        new WorkbookFiles.SheetType("学期", "name begins ends", "学期 开始日期 结束日期"),
        new WorkbookFiles.SheetType("教师","code name email initials","工号 姓名 邮箱 姓名缩写"),
        new WorkbookFiles.SheetType("学生","code name email cohort program initials","学号 姓名 邮箱 行政班 专业 姓名缩写"),
        new WorkbookFiles.SheetType("课程", "code title description", "课程号 课程名称 简介"),
        new WorkbookFiles.SheetType("教学班", "term code course teacher cohort weekday starts finishes room", "学期 教学班号 课程号 教师工号 行政班 星期 开始时间 结束时间 教室"),
        new WorkbookFiles.SheetType("选课", "term section student", "学期 教学班号 学号")
    );
    private final Db db;
    private final Access access;
    private final Catalog catalog;
    private final AccountCredentials credentials;
    private final TransactionTemplate tx;
    private final ObjectMapper json;

    Imports(Db db, Access access, Catalog catalog, AccountCredentials credentials, TransactionTemplate tx, ObjectMapper json) {
        this.db = db;
        this.access = access;
        this.catalog = catalog;
        this.credentials = credentials;
        this.tx = tx;
        this.json = json;
    }

    @GetMapping("/template")
    Object template(HttpServletRequest request) {
        access.role(request, "admin");
        return WorkbookFiles.download("CampusFlow-import.xlsx", TYPES, Map.of());
    }

    @GetMapping("/export")
    Object export(HttpServletRequest request) {
        access.role(request, "admin");
        return WorkbookFiles.download("CampusFlow-data.xlsx", TYPES, Map.of(
            "学期", db.list("SELECT name,begins,ends FROM terms ORDER BY begins"),
            "教师", db.list("SELECT code,name,CASE WHEN email LIKE '%campusflow.invalid' THEN '' ELSE email END AS email FROM people WHERE kind='teacher' AND archived=FALSE ORDER BY code"),
            "学生", db.list("SELECT code,name,CASE WHEN email LIKE '%campusflow.invalid' THEN '' ELSE email END AS email,cohort,program FROM people WHERE kind='student' AND archived=FALSE ORDER BY code"),
            "课程", db.list("SELECT code,title,description FROM courses WHERE archived=FALSE ORDER BY code"),
            "教学班", db.list("""
                SELECT t.name AS term,s.code,c.code AS course,p.code AS teacher,s.cohort,s.weekday,s.starts,s.finishes,s.room
                FROM sections s JOIN courses c ON c.id=s.course_id JOIN terms t ON t.id=s.term_id JOIN people p ON p.id=s.teacher_id
                WHERE s.archived=FALSE ORDER BY t.begins,s.code
                """),
            "选课", db.list("""
                SELECT t.name AS term,s.code AS section,p.code AS student FROM enrollments e JOIN people p ON p.id=e.student_id
                JOIN sections s ON s.id=e.section_id JOIN terms t ON t.id=s.term_id WHERE s.archived=FALSE AND p.archived=FALSE
                ORDER BY t.begins,s.code,p.code
                """)));
    }

    @GetMapping("/alerts")
    List<Issue> alert(HttpServletRequest request) throws JsonProcessingException {
        var actor=access.role(request,"admin");
        var issue=db.one("SELECT report FROM import_alerts WHERE actor=?",actor.id());
        return issue==null?List.of():json.readValue(string(issue,"report"),new TypeReference<>() {});
    }

    record Issue(String sheet, int line, String message) {}
    record Counts(int created,int updated,int skipped,List<Issue> errors,List<AccountCredentials.Initial> accounts) {}
    private enum Result { CREATED, UPDATED, SKIPPED }

    @PostMapping("/preview")
    Map<String, Object> preview(HttpServletRequest request, @RequestParam MultipartFile file) throws JsonProcessingException {
        var actor = access.role(request, "admin");
        var rows = WorkbookFiles.read(file, TYPES);
        Counts counts = tx.execute(status -> {
            var result = apply(rows, true);
            status.setRollbackOnly();
            return result;
        });
        String id = Db.id();
        long now = System.currentTimeMillis();
        db.exec("DELETE FROM import_plans WHERE created<?", now - 3_600_000);
        if (counts.errors().isEmpty()) {
            db.exec("INSERT INTO import_plans(id,actor,payload,created) VALUES(?,?,?,?)", id,actor.id(),json.writeValueAsString(rows),now);
            db.exec("DELETE FROM import_alerts WHERE actor=?",actor.id());
        } else {
            db.exec("""
                INSERT INTO import_alerts(actor,problems,report) VALUES(?,?,?)
                ON DUPLICATE KEY UPDATE problems=VALUES(problems),report=VALUES(report),updated=CURRENT_TIMESTAMP
                """,actor.id(),counts.errors().size(),json.writeValueAsString(counts.errors()));
        }
        return Map.of("plan", counts.errors().isEmpty() ? id : "", "counts", counts, "rows", rows.size());
    }

    @PostMapping("/{id}/confirm")
    Counts commit(HttpServletRequest request, @PathVariable String id) {
        var actor = access.role(request, "admin");
        return tx.execute(status -> {
            var plan = db.one("SELECT * FROM import_plans WHERE id=? AND actor=? FOR UPDATE", id, actor.id());
            if (plan == null || ((Number) plan.get("created")).longValue() < System.currentTimeMillis() - 3_600_000) {
                throw bad("导入预览已过期，请重新上传");
            }
            List<WorkbookFiles.RowData> rows;
            try { rows = json.readValue(string(plan, "payload"), new TypeReference<>() {}); }
            catch (JsonProcessingException e) { throw bad("预览已失效，请重新上传"); }
            Counts result = apply(rows, false);
            db.exec("DELETE FROM import_plans WHERE id=?", id);
            db.audit(actor.id(),"批量导入","新增 "+result.created()+" 条，更新 "+result.updated()+" 条");
            return result;
        });
    }

    private Counts apply(List<WorkbookFiles.RowData> rows, boolean preview) {
        int created=0,updated=0,skipped=0;
        List<Issue> errors=new ArrayList<>();
        List<AccountCredentials.Initial> accounts=new ArrayList<>();
        Set<List<String>> seen=new HashSet<>();
        for (var row : rows) {
            try {
                if (row.sheet().equals("教师") || row.sheet().equals("学生")) {
                    String code=required(row.values(),"code",64);
                    if (!seen.add(List.of(row.sheet(),code.toLowerCase(Locale.ROOT)))) throw bad("工作表内有重复的编号");
                    switch (savePerson(row,preview,accounts)) {
                        case CREATED -> created++;
                        case UPDATED -> updated++;
                        case SKIPPED -> skipped++;
                    }
                } else if (save(row)) created++;
                else skipped++;
            } catch (Problem | DataIntegrityViolationException ex) {
                String message = ex instanceof Problem ? ex.getMessage() : "编号或邮箱已被占用，请核对记录";
                if (!preview) throw bad(row.sheet() + "第 " + row.line() + " 行：" + message);
                if (errors.size() < 100) errors.add(new Issue(row.sheet(), row.line(), message));
            }
        }
        return new Counts(created,updated,skipped,errors,accounts);
    }

    private Result savePerson(WorkbookFiles.RowData row,boolean preview,List<AccountCredentials.Initial> accounts) {
        var values=new LinkedHashMap<>(row.values());
        String kind=row.sheet().equals("教师")?"teacher":"student";
        values.put("kind",kind);
        String code=required(values,"code",64),name=required(values,"name",80);
        String override=text(values,"initials",32);
        var old=db.one("SELECT * FROM people WHERE kind=? AND code=? FOR UPDATE",kind,code);
        if (old!=null && truth(old,"archived")) throw bad("该编号已归档，请先恢复教务档案");
        String id=old==null?"":string(old,"id");
        boolean updated=old!=null && (!name.equals(old.get("name")) || !text(values,"cohort",100).equals(old.get("cohort"))
            || !text(values,"program",100).equals(old.get("program")));
        if (old==null || updated) id=catalog.save("people",id,values);
        var person=exists(db.one("SELECT * FROM people WHERE id=?",id));
        var user=db.one("SELECT role FROM users WHERE email=?",person.get("email"));
        if (user!=null && !kind.equals(user.get("role"))) throw bad("该档案邮箱已关联不同身份的账号");
        if (user==null) {
            AccountCredentials.initials(name,override);
            if (!preview) {
                var created=credentials.open(person,override);
                if (created!=null) accounts.add(created);
            }
        }
        return old==null ? Result.CREATED : updated || user==null ? Result.UPDATED : Result.SKIPPED;
    }

    private boolean save(WorkbookFiles.RowData row) {
        var v = new LinkedHashMap<>(row.values());
        switch (row.sheet()) {
            case "学期" -> {
                String name = required(v, "name", 100);
                var old = db.one("SELECT * FROM terms WHERE name=?", name);
                if (old != null) {
                    agree(date(v,"begins").toString(), string(old,"begins"));
                    agree(date(v,"ends").toString(), string(old,"ends"));
                    return false;
                }
                catalog.save("terms", "", v);
            }
            case "课程" -> {
                var old = db.one("SELECT * FROM courses WHERE code=?", required(v,"code",64));
                if (old != null) {
                    agree(required(v,"title",120), string(old,"title"));
                    agree(text(v,"description",2000), string(old,"description"));
                    return false;
                }
                catalog.save("courses", "", v);
            }
            case "教学班" -> {
                String term = term(v);
                String course = lookup("SELECT id FROM courses WHERE code=?", required(v,"course",64), "课程号不存在");
                String teacher = lookup("SELECT id FROM people WHERE kind='teacher' AND code=?", required(v,"teacher",64), "教师工号不存在");
                var old = db.one("SELECT * FROM sections WHERE term_id=? AND code=?", term, required(v,"code",64));
                if (old != null) {
                    agree(course,string(old,"course_id"));
                    agree(teacher,string(old,"teacher_id"));
                    agree(Integer.toString(integer(v,"weekday",1,7)),string(old,"weekday"));
                    agree(time(v,"starts").toString(),java.time.LocalTime.parse(string(old,"starts")).toString());
                    agree(time(v,"finishes").toString(),java.time.LocalTime.parse(string(old,"finishes")).toString());
                    agree(required(v,"room",100),string(old,"room"));
                    return false;
                }
                v.put("term_id",term);
                v.put("course_id",course);
                v.put("teacher_id",teacher);
                catalog.save("sections","",v);
            }
            case "选课" -> {
                var section = db.one("SELECT id FROM sections WHERE term_id=? AND code=?", term(v), required(v,"section",64));
                if (section == null) throw bad("教学班号不存在");
                String student = lookup("SELECT id FROM people WHERE kind='student' AND code=?", required(v,"student",64), "学号不存在");
                return catalog.enroll(string(section,"id"), student);
            }
            default -> throw bad("未知工作表");
        }
        return true;
    }

    private String term(Map<String, String> v) {
        return lookup("SELECT id FROM terms WHERE name=?", required(v,"term",100), "学期不存在");
    }

    private String lookup(String sql, String code, String message) {
        var row = db.one(sql, code);
        if (row == null) throw bad(message);
        return string(row,"id");
    }

    private static void agree(String imported, String existing) {
        if (!imported.equals(existing)) throw bad("已有同编号记录，内容有差异，请先在管理页核对");
    }
}
