package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
class Teaching {
    private final Db db;
    private final Access access;
    private final FilesStore files;

    Teaching(Db db, Access access, FilesStore files) {
        this.db = db; this.access = access; this.files = files;
    }

    @GetMapping("/dashboard")
    Map<String,Object> dashboard(HttpServletRequest request) {
        return dashboard(access.actor(request));
    }

    Map<String,Object> dashboard(Access.Actor user) {
        var sections = access.sections(user);
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("date",Db.today());
        out.put("sections",sections);
        out.put("notices",notifications(user));
        var currentTerm = db.one("""
            SELECT t.* FROM terms t LEFT JOIN app_settings st ON st.setting_value=t.id AND st.name='current_term'
            WHERE st.name IS NOT NULL OR (t.begins<=? AND t.ends>=?)
            ORDER BY CASE WHEN st.name IS NULL THEN 1 ELSE 0 END,t.begins DESC LIMIT 1
            """,Db.today(),Db.today());
        out.put("term",currentTerm);
        out.put("changes",Planning.forUser(db,access,user));
        out.put("profile",access.profile(user));
        if (user.is("admin")) {
            Object termId=currentTerm==null?null:currentTerm.get("id");
            out.put("counts",Map.of(
                "students",termId==null?db.count("SELECT COUNT(*) FROM people WHERE kind='student' AND archived=FALSE"):
                    db.count("SELECT COUNT(DISTINCT e.student_id) FROM enrollments e JOIN sections s ON s.id=e.section_id JOIN people p ON p.id=e.student_id WHERE s.term_id=? AND s.archived=FALSE AND p.archived=FALSE",termId),
                "teachers",termId==null?db.count("SELECT COUNT(*) FROM people WHERE kind='teacher' AND archived=FALSE"):
                    db.count("SELECT COUNT(DISTINCT teacher_id) FROM sections WHERE term_id=? AND archived=FALSE",termId),
                "courses",termId==null?db.count("SELECT COUNT(*) FROM courses WHERE archived=FALSE"):
                    db.count("SELECT COUNT(DISTINCT course_id) FROM sections WHERE term_id=? AND archived=FALSE",termId),
                "unbound",db.count("""
                    SELECT COUNT(*) FROM people p WHERE p.archived=FALSE
                    AND NOT EXISTS(SELECT 1 FROM users u WHERE u.email=p.email AND u.role=p.kind AND u.active=TRUE)
                    """)));
            out.put("recent",db.list("SELECT * FROM audit ORDER BY created DESC LIMIT 7"));
            out.put("pending",db.count("SELECT COUNT(*) FROM requests WHERE kind='roster' AND state='pending'"));
            out.put("importProblems",db.count("SELECT COALESCE(SUM(problems),0) FROM import_alerts WHERE actor=?",user.id()));
            return out;
        }
        var profile = access.profile(user);
        var ids = sections.stream().filter(row -> !truth(row,"archived")).map(row -> row.get("id")).toArray();
        if (ids.length == 0 || profile == null) {
            out.put("live",List.of()); out.put("work",List.of()); out.put("insights",List.of());
            out.put("pendingItems",List.of());out.put("topicInsights",List.of());out.put("pendingQuestions",List.of());
            return out;
        }
        String filter = " IN (" + String.join(",", Collections.nCopies(ids.length,"?")) + ")";
        out.put("live",db.list("""
            SELECT l.id,l.title,l.section_id,l.held_on,c.title AS course FROM lessons l JOIN sections s ON s.id=l.section_id
            JOIN courses c ON c.id=s.course_id WHERE l.state='live' AND l.section_id
            """ + filter + " ORDER BY l.held_on DESC",ids));
        var args = new ArrayList<>(Arrays.asList(ids)); args.add(0,profile.get("id"));
        if (user.is("student")) {
            var topicArgs = new ArrayList<>(Arrays.asList(ids)); topicArgs.add(0,profile.get("id"));
            out.put("pendingItems",db.list("""
                SELECT l.id,l.title,l.held_on,COUNT(*) AS total FROM lessons l JOIN lesson_topics t ON t.lesson_id=l.id
                LEFT JOIN topic_votes v ON v.topic_id=t.id AND v.student_id=? WHERE v.topic_id IS NULL AND l.state='ended'
                AND l.section_id
                """ + filter + " GROUP BY l.id,l.title,l.held_on ORDER BY l.held_on DESC LIMIT 10",topicArgs.toArray()));
            out.put("work",db.list("""
                SELECT a.*,c.title AS course,su.state FROM assignments a JOIN sections s ON s.id=a.section_id JOIN courses c ON c.id=s.course_id
                LEFT JOIN submissions su ON su.assignment_id=a.id AND su.student_id=? WHERE (su.state IS NULL OR su.state IN ('draft','returned'))
                AND a.section_id
                """ + filter + " ORDER BY a.deadline LIMIT 8",args.toArray()));
            out.put("insights",db.list("""
                SELECT f.page_no,l.id,l.title,f.note,f.created FROM feedback f JOIN lessons l ON l.id=f.lesson_id
                WHERE f.student_id=? AND l.section_id
                """ + filter + " ORDER BY f.created DESC LIMIT 6",args.toArray()));
        } else {
            out.put("topicInsights",db.list("""
                SELECT t.title,l.id,l.title AS lesson_name,COUNT(*) AS total FROM topic_votes v
                JOIN lesson_topics t ON t.id=v.topic_id JOIN lessons l ON l.id=t.lesson_id
                WHERE v.rating IN ('unsure','practice') AND l.section_id
                """ + filter + " GROUP BY t.id,t.title,l.id,l.title ORDER BY MAX(l.held_on) DESC,COUNT(*) DESC LIMIT 6",ids));
            out.put("pendingQuestions",db.list("""
                SELECT q.section_id,q.body,q.created,u.name FROM questions q JOIN users u ON u.id=q.user_id
                WHERE q.answer='' AND q.section_id
                """ + filter + " ORDER BY q.created DESC LIMIT 8",ids));
            out.put("pendingItems",db.list("""
                SELECT r.id,r.section_id,l.title,u.name,r.kind,r.created FROM requests r JOIN users u ON u.id=r.user_id
                LEFT JOIN lessons l ON l.id=r.lesson_id WHERE r.state='pending' AND r.kind<>'roster' AND r.section_id
                """ + filter + " ORDER BY r.created DESC LIMIT 10",ids));
            out.put("work",db.list("""
                SELECT a.id,a.title,a.section_id,c.title AS course,COUNT(*) AS total FROM submissions su
                JOIN assignments a ON a.id=su.assignment_id JOIN sections s ON s.id=a.section_id JOIN courses c ON c.id=s.course_id
                WHERE su.state='submitted' AND a.section_id
                """ + filter + " GROUP BY a.id,a.title,a.section_id,c.title ORDER BY a.title LIMIT 8",ids));
            out.put("insights",db.list("""
                SELECT l.id,l.title,f.page_no,COUNT(*) AS total FROM feedback f JOIN lessons l ON l.id=f.lesson_id WHERE l.section_id
                """ + filter + " GROUP BY l.id,l.title,f.page_no ORDER BY MAX(f.created) DESC LIMIT 6",ids));
        }
        return out;
    }

    @GetMapping("/sections/{id}")
    Map<String,Object> section(HttpServletRequest req,@PathVariable String id) {
        var user = access.actor(req);
        var section = access.section(user,id,false);
        boolean staff = !user.is("student");
        String person = staff ? "" : access.person(user);
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("section",section);
        out.put("peers",access.sections(user).stream().filter(row -> section.get("course_id").equals(row.get("course_id")) && !id.equals(row.get("id"))).toList());
        out.put("lessons",db.list("""
            SELECT l.*,d.name AS deck_name,d.pages,a.state AS my_attendance FROM lessons l
            LEFT JOIN decks d ON d.id=l.deck_id LEFT JOIN attendance a ON a.lesson_id=l.id AND a.student_id=?
            WHERE l.section_id=? ORDER BY l.held_on DESC,l.id
            """,person,id));
        out.put("assignments",db.list("""
            SELECT a.*,m.filename,s.state AS my_state,s.submitted,s.score,s.comment_text,
            (SELECT COUNT(*) FROM submissions ss WHERE ss.assignment_id=a.id AND ss.state='submitted') AS pending
            FROM assignments a LEFT JOIN media m ON m.id=a.media_id LEFT JOIN submissions s ON s.assignment_id=a.id AND s.student_id=?
            WHERE a.section_id=? ORDER BY a.deadline DESC
            """,person,id));
        out.put("resources",db.list("""
            SELECT r.*,m.filename FROM resources r LEFT JOIN media m ON m.id=r.media_id WHERE r.section_id=? ORDER BY r.chapter,r.title
            """,id));
        out.put("announcements",db.list("SELECT * FROM announcements WHERE section_id=? ORDER BY created DESC",id));
        out.put("scheduleChanges",db.list(Planning.CHANGES+" WHERE ch.section_id=? ORDER BY ch.held_on DESC LIMIT 12",id));
        out.put("questions",db.list("""
            SELECT q.*,u.name,l.title AS lesson_title FROM questions q JOIN users u ON u.id=q.user_id
            LEFT JOIN question_lessons ql ON ql.question_id=q.id LEFT JOIN lessons l ON l.id=ql.lesson_id
            WHERE q.section_id=? AND (q.personal=FALSE OR ?=TRUE OR q.user_id=?) ORDER BY q.created DESC
            """,id,staff,user.id()));
        if (staff) {
            out.put("roster",db.list("""
                SELECT p.id,p.code,p.name,p.email,p.cohort FROM enrollments e JOIN people p ON p.id=e.student_id
                WHERE e.section_id=? ORDER BY p.code
                """,id));
            out.put("requests",db.list("""
                SELECT r.*,u.name,l.title AS lesson FROM requests r JOIN users u ON u.id=r.user_id
                LEFT JOIN lessons l ON l.id=r.lesson_id WHERE r.section_id=? AND r.kind<>'roster'
                ORDER BY r.created DESC
                """,id));
            out.put("decks",db.list("SELECT * FROM decks WHERE section_id=? ORDER BY created DESC",id));
            out.put("topicReviews",db.list("""
                SELECT t.id,t.title,t.lesson_id,r.resolved,l.title AS source_title,a.title AS target_title FROM topic_reviews r
                JOIN lesson_topics t ON t.id=r.topic_id JOIN lessons l ON l.id=t.lesson_id
                LEFT JOIN lessons a ON a.id=r.target_lesson WHERE l.section_id=? ORDER BY r.resolved,l.held_on DESC
                """,id));
            out.put("reviews",db.list("""
                SELECT r.*,l.title AS source_title,t.title AS target_title FROM review_items r
                JOIN lessons l ON l.id=r.source_lesson LEFT JOIN lessons t ON t.id=r.target_lesson
                WHERE r.section_id=? ORDER BY r.resolved,l.held_on DESC,r.page_no
                """,id));
        } else {
            out.put("grade",db.one("SELECT score FROM grade_publications WHERE section_id=? AND student_id=?",id,person));
        }
        return out;
    }

    @PostMapping("/sections/{id}/announcement")
    @Transactional
    Map<String,Object> announcement(HttpServletRequest req,@PathVariable String id,@RequestBody Map<String,Object> input) {
        var user = access.actor(req);
        access.section(user,id,true);
        String title = required(input,"title",140), body = required(input,"body",4000);
        var targets=new LinkedHashSet<String>();targets.add(id);
        if(input.get("sections") instanceof List<?> others) {
            if(others.size()>100) throw bad("一次最多选择 100 个教学班");
            for(Object section:others) targets.add(section.toString());
        }
        for(String section:targets) {
            access.section(user,section,true);
            db.exec("INSERT INTO announcements(id,section_id,author_id,title,body) VALUES(?,?,?,?,?)",Db.id(),section,user.id(),title,body);
            db.notifySection(section,title,"#course/"+section+"/materials");
        }
        return Map.of("ok",true);
    }

    /**
     * 教师端教学运行概览
     * 汇总教学班学生、课次、作业、考勤、课堂反馈和知识点反馈。
     */
    @GetMapping("/sections/{id}/teaching-summary")
    Map<String,Object> teachingSummary(
            HttpServletRequest req,
            @PathVariable String id) {

        // 仅允许任课教师访问自己的教学班
        var teacher = access.role(req, "teacher");
        access.section(teacher, id, false);

        Map<String,Object> summary = new LinkedHashMap<>();

        // 1. 教学班学生人数
        summary.put("students",
                db.count(
                        "SELECT COUNT(*) FROM enrollments WHERE section_id=?",
                        id
                )
        );

        // 2. 作业总数
        summary.put("assignments",
                db.count(
                        "SELECT COUNT(*) FROM assignments WHERE section_id=?",
                        id
                )
        );

        // 3. 已提交作业数量（包含已批改）
        summary.put("submitted",
                db.count("""
                SELECT COUNT(*)
                FROM submissions su
                JOIN assignments a ON a.id=su.assignment_id
                WHERE a.section_id=?
                  AND su.state IN ('submitted','graded')
                """, id)
        );

        // 4. 待处理作业数量
        // 包括尚未提交、草稿和已退回待订正的作业
        summary.put("pending",
                db.count("""
                SELECT COUNT(*)
                FROM enrollments e
                JOIN assignments a ON a.section_id=e.section_id
                LEFT JOIN submissions su
                    ON su.assignment_id=a.id
                    AND su.student_id=e.student_id
                WHERE e.section_id=?
                  AND (su.state IS NULL
                       OR su.state IN ('draft','returned'))
                """, id)
        );

        // 5. 已批改作业数量
        summary.put("graded",
                db.count("""
                SELECT COUNT(*)
                FROM submissions su
                JOIN assignments a ON a.id=su.assignment_id
                WHERE a.section_id=?
                  AND su.state='graded'
                """, id)
        );

        // 6. 考勤情况统计
        summary.put("attendance",
                db.list("""
                SELECT a.state, COUNT(*) AS total
                FROM attendance a
                JOIN lessons l ON l.id=a.lesson_id
                WHERE l.section_id=?
                GROUP BY a.state
                ORDER BY a.state
                """, id)
        );

        // 7. 知识点掌握情况
        summary.put("topics",
                db.list("""
                SELECT v.rating, COUNT(*) AS total
                FROM topic_votes v
                JOIN lesson_topics t ON t.id=v.topic_id
                JOIN lessons l ON l.id=t.lesson_id
                WHERE l.section_id=?
                GROUP BY v.rating
                ORDER BY v.rating
                """, id)
        );

        // 8. 最近发布的作业及提交、批改情况
        summary.put("recentAssignments",
                db.list("""
                SELECT
                    a.id,
                    a.title,
                    a.deadline,
                    a.max_score,
                    (
                        SELECT COUNT(*)
                        FROM submissions su
                        WHERE su.assignment_id=a.id
                          AND su.state IN ('submitted','graded')
                    ) AS submitted,
                    (
                        SELECT COUNT(*)
                        FROM submissions su
                        WHERE su.assignment_id=a.id
                          AND su.state='graded'
                    ) AS graded
                FROM assignments a
                WHERE a.section_id=?
                ORDER BY a.deadline DESC
                LIMIT 8
                """, id)
        );

        // 9. 课堂反馈数量
        summary.put("feedbackCount",
                db.count("""
                SELECT COUNT(*)
                FROM feedback f
                JOIN lessons l ON l.id=f.lesson_id
                WHERE l.section_id=?
                """, id)
        );

        // 10. 尚未回复的问题数量
        summary.put("unansweredQuestions",
                db.count("""
                SELECT COUNT(*)
                FROM questions
                WHERE section_id=?
                  AND answer=''
                """, id)
        );

        // 返回统计结果
        return summary;
    }

    @PostMapping("/sections/{id}/resources")
    @Transactional
    Map<String,Object> addResource(HttpServletRequest req,@PathVariable String id,@RequestParam Map<String,String> values,
            @RequestParam(required=false) MultipartFile file) {
        var user = access.actor(req);
        access.section(user,id,true);
        String title = required(values,"title",140);
        String chapter = required(values,"chapter",100);
        String link = text(values,"link",1000);
        if (!link.isBlank()) {
            try {
                var uri = URI.create(link);
                if (uri.getHost() == null || !Set.of("http","https").contains(uri.getScheme())) throw bad("请输入 http 或 https 链接");
            } catch (IllegalArgumentException e) { throw bad("链接格式错误"); }
        }
        String media = files.save(file,user.id());
        if (media == null && link.isBlank()) throw bad("请上传附件或提供链接");
        db.exec("INSERT INTO resources(id,section_id,chapter,title,link,media_id) VALUES(?,?,?,?,?,?)",Db.id(),id,chapter,title,link,media);
        return Map.of("ok",true);
    }

    @PostMapping("/sections/{id}/assignments")
    @Transactional
    Map<String,Object> assignment(HttpServletRequest req,@PathVariable String id,@RequestParam Map<String,String> input,
            @RequestParam(name="sections",required=false) List<String> extra,@RequestParam(required=false) MultipartFile file) {
        var user = access.actor(req);
        var targets = new LinkedHashSet<String>(); targets.add(id);
        if (extra != null) targets.addAll(extra);
        for (String section : targets) access.section(user,section,true);
        String title = required(input,"title",140), body = required(input,"body",4000);
        var deadline = datetime(input,"deadline");
        var score = number(input,"max_score",1,1000);
        String media = files.save(file,user.id());
        for (String section : targets) {
            String assignment=Db.id();
            db.exec("INSERT INTO assignments(id,section_id,title,body,deadline,max_score,allow_late,media_id) VALUES(?,?,?,?,?,?,?,?)",
                assignment,section,title,body,deadline,score,flag(input,"allow_late"),media);
            db.exec("INSERT INTO assignment_rules(assignment_id,resubmit) VALUES(?,?)",assignment,flag(input,"resubmit"));
            db.notifySection(section,"新作业 · "+title,"#course/"+section+"/work");
        }
        return Map.of("ok",true);
    }

    @GetMapping("/assignments/{id}")
    Map<String,Object> assignmentDetail(HttpServletRequest req,@PathVariable String id) {
        var user = access.actor(req);
        var assignment = assignment(id);
        String section = string(assignment,"section_id");
        access.section(user,section,false);
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("assignment",assignment);
        if (user.is("student")) {
            out.put("mine",db.one("""
                SELECT s.*,m.filename,n.media_id AS note_media,nm.filename AS note_file FROM submissions s 
                LEFT JOIN media m ON m.id=s.media_id LEFT JOIN submission_notes n ON n.assignment_id=s.assignment_id AND n.student_id=s.student_id
                LEFT JOIN media nm ON nm.id=n.media_id WHERE s.assignment_id=? AND s.student_id=?
                """,id,access.person(user)));
        } else {
            out.put("submissions",db.list("""
                SELECT p.id,p.name,p.code,s.body,s.media_id,s.state,s.submitted,s.score,s.comment_text,m.filename,
                       n.media_id AS note_media,nm.filename AS note_file
                FROM enrollments e JOIN people p ON p.id=e.student_id
                LEFT JOIN submissions s ON s.student_id=p.id AND s.assignment_id=?
                LEFT JOIN media m ON m.id=s.media_id LEFT JOIN submission_notes n ON n.assignment_id=s.assignment_id AND n.student_id=s.student_id
                LEFT JOIN media nm ON nm.id=n.media_id WHERE e.section_id=? ORDER BY p.code
                """,id,section));
        }
        return out;
    }

    private Map<String,Object> assignment(String id) {
        return exists(db.one("SELECT a.*,m.filename,COALESCE(r.resubmit,FALSE) AS resubmit FROM assignments a LEFT JOIN media m ON m.id=a.media_id LEFT JOIN assignment_rules r ON r.assignment_id=a.id WHERE a.id=?",id));
    }

    @PostMapping("/assignments/{id}/submit")
    @Transactional
    Map<String,Object> submit(HttpServletRequest req,@PathVariable String id,@RequestParam Map<String,String> input,
            @RequestParam(required=false) MultipartFile file) {
        var user = access.role(req,"student");
        var assignment = assignment(id);
        db.one("SELECT id FROM assignments WHERE id=? FOR UPDATE",id);
        var section = access.section(user,string(assignment,"section_id"),false);
        if (truth(section,"archived")) throw bad("教学班已归档");
        String person = access.person(user);
        var existing = db.one("SELECT * FROM submissions WHERE assignment_id=? AND student_id=? FOR UPDATE",id,person);
        String oldState = existing == null ? "" : string(existing,"state");
        String mode = option(input,"mode","draft","submitted");
        if (oldState.equals("graded")) throw bad("作业已评分，老师退回后可订正");
        if (oldState.equals("submitted") && !truth(assignment,"resubmit")) throw bad("这次作业提交后由老师退回才可订正");
        if (oldState.equals("submitted") && mode.equals("draft")) throw bad("已提交的作业可以直接更新提交");
        LocalDateTime deadline = LocalDateTime.parse(string(assignment,"deadline").replace(' ','T'));
        if (Db.now().isAfter(deadline) && !truth(assignment,"allow_late") && !oldState.equals("returned")) throw bad("作业提交已截止");
        if (oldState.equals("returned") && mode.equals("draft")) mode = "returned";
        String body = text(input,"body",4000);
        String media = files.save(file,user.id());
        if (media == null && existing != null) media = (String) existing.get("media_id");
        if (mode.equals("submitted") && body.isBlank() && media == null) throw bad("请填写作业内容或上传附件");
        LocalDateTime submitted = mode.equals("submitted") ? Db.now() : null;
        db.exec("""
            INSERT INTO submissions(assignment_id,student_id,body,media_id,state,submitted) VALUES(?,?,?,?,?,?)
            ON DUPLICATE KEY UPDATE body=VALUES(body),media_id=VALUES(media_id),state=VALUES(state),submitted=VALUES(submitted)
            """,id,person,body,media,mode,submitted);
        return Map.of("state",mode,"receipt",submitted == null ? "" : submitted.toString());
    }

    @PostMapping("/assignments/{id}/grade/{person}")
    @Transactional
    Map<String,Object> grade(HttpServletRequest req,@PathVariable String id,@PathVariable String person,@RequestParam Map<String,String> input,@RequestParam(required=false) MultipartFile file) {
        var user = access.actor(req);
        var assignment = assignment(id);
        String section = string(assignment,"section_id");
        access.section(user,section,true); access.enrollment(section,person);
        String mode = option(input,"mode","graded","returned");
        var submitted = exists(db.one("SELECT state FROM submissions WHERE assignment_id=? AND student_id=? FOR UPDATE",id,person));
        if (!Set.of("submitted","graded").contains(string(submitted,"state"))) throw bad("该作业当前未提交");
        var score = mode.equals("graded") ? number(input,"score",0,((Number)assignment.get("max_score")).intValue()) : null;
        String comment = mode.equals("returned") ? required(input,"comment",2000) : text(input,"comment",2000);
        db.exec("UPDATE submissions SET score=?,comment_text=?,state=? WHERE assignment_id=? AND student_id=?",score,comment,mode,id,person);
        String annotation=files.save(file,user.id());
        if(annotation!=null) db.exec("""
            INSERT INTO submission_notes(assignment_id,student_id,media_id) VALUES(?,?,?)
            ON DUPLICATE KEY UPDATE media_id=VALUES(media_id)
            """,id,person,annotation);
        notifyPerson(person,mode.equals("graded")?"作业已评分":"作业需要订正","#assignment/"+id);
        db.audit(user.id(),"批阅作业",id+" · "+person);
        return Map.of("ok",true);
    }

    @PostMapping("/assignments/{id}/remind")
    @Transactional
    Map<String,Object> remind(HttpServletRequest req,@PathVariable String id) {
        var user = access.actor(req);
        var assignment = assignment(id);
        String section = string(assignment,"section_id");
        access.section(user,section,true);
        int count = db.exec("""
            INSERT INTO notifications(id,user_id,title,link)
            SELECT UUID(),u.id,?,? FROM enrollments e JOIN people p ON p.id=e.student_id
            JOIN users u ON u.email=p.email AND u.role='student' AND u.active=TRUE
            LEFT JOIN submissions s ON s.student_id=p.id AND s.assignment_id=?
            WHERE e.section_id=? AND (s.state IS NULL OR s.state IN ('draft','returned'))
            ""","作业待提交 · "+assignment.get("title"),"#assignment/"+id,id,section);
        db.audit(user.id(),"提醒提交作业",id+" · "+count+" 人");
        return Map.of("sent",count);
    }

    @GetMapping("/files/{id}")
    Object file(HttpServletRequest req,@PathVariable String id,@RequestParam String section) {
        var user = access.actor(req);
        access.section(user,section,false);
        if (db.count("""
            SELECT (SELECT COUNT(*) FROM resources WHERE media_id=? AND section_id=?)
                 + (SELECT COUNT(*) FROM assignments WHERE media_id=? AND section_id=?)
            """,id,section,id,section) == 0) {
            String own = user.is("student") ? access.person(user) : "";
            if (db.count("""
                SELECT COUNT(*) FROM submissions s JOIN assignments a ON a.id=s.assignment_id
                WHERE s.media_id=? AND a.section_id=? AND (?='' OR s.student_id=?)
                """,id,section,own,own) == 0 && db.count("""
                SELECT COUNT(*) FROM submission_notes n JOIN assignments a ON a.id=n.assignment_id
                WHERE n.media_id=? AND a.section_id=? AND (?='' OR n.student_id=?)
                """,id,section,own,own) == 0) throw forbidden();
        }
        return files.download(id);
    }

    @PostMapping("/sections/{id}/questions")
    @Transactional
    Map<String,Object> question(HttpServletRequest req,@PathVariable String id,@RequestBody Map<String,Object> input) {
        var student = access.role(req,"student");
        var section = access.section(student,id,false);
        if (truth(section,"archived")) throw bad("教学班已归档");
        String question=Db.id(), lesson=text(input,"lesson",36);
        if(!lesson.isBlank()) exists(db.one("SELECT id FROM lessons WHERE id=? AND section_id=?",lesson,id));
        db.exec("INSERT INTO questions(id,section_id,user_id,body,personal) VALUES(?,?,?,?,?)",question,id,student.id(),
            required(input,"body",1200),flag(input,"personal"));
        if(!lesson.isBlank()) db.exec("INSERT INTO question_lessons(question_id,lesson_id) VALUES(?,?)",question,lesson);
        notifyPerson(string(section,"teacher_id"),"新的课程提问","#course/"+id+"/questions");
        return Map.of("ok",true);
    }

    @PostMapping("/questions/{id}/answer")
    @Transactional
    Map<String,Object> answer(HttpServletRequest req,@PathVariable String id,@RequestBody Map<String,Object> input) {
        var q = exists(db.one("SELECT * FROM questions WHERE id=?",id));
        access.section(access.actor(req),string(q,"section_id"),true);
        db.exec("UPDATE questions SET answer=? WHERE id=?",required(input,"answer",2000),id);
        db.notifyUser(string(q,"user_id"),"老师回复了你的问题","#course/"+q.get("section_id")+"/questions");
        return Map.of("ok",true);
    }

    @GetMapping("/notifications")
    List<Map<String,Object>> notifications(HttpServletRequest req) { return notifications(access.actor(req)); }

    private List<Map<String,Object>> notifications(Access.Actor user) {
        return db.list("SELECT * FROM notifications WHERE user_id=? ORDER BY created DESC,id LIMIT 150",user.id());
    }

    @PostMapping("/notifications/read")
    Map<String,Object> seen(HttpServletRequest req) {
        db.exec("UPDATE notifications SET seen=TRUE WHERE user_id=?",access.actor(req).id());
        return Map.of("ok",true);
    }

    @GetMapping("/notices/{id}")
    Map<String,Object> notice(HttpServletRequest req,@PathVariable String id) {
        var actor = access.actor(req);
        var notice = exists(db.one("SELECT * FROM announcements WHERE id=?",id));
        if (!actor.is("admin") && db.count("SELECT COUNT(*) FROM notifications WHERE link=? AND user_id=?","#notice/"+id,actor.id()) == 0) {
            throw forbidden();
        }
        return notice;
    }

    @GetMapping("/requests")
    List<Map<String,Object>> requests(HttpServletRequest req) {
        var student = access.role(req,"student");
        return db.list("""
            SELECT r.*,l.title AS lesson,c.title AS course FROM requests r LEFT JOIN lessons l ON l.id=r.lesson_id
            LEFT JOIN sections s ON s.id=r.section_id LEFT JOIN courses c ON c.id=s.course_id
            WHERE r.user_id=? ORDER BY r.created DESC
            """,student.id());
    }

    @PostMapping("/requests")
    @Transactional
    Map<String,Object> request(HttpServletRequest req,@RequestBody Map<String,Object> input) {
        var user = access.role(req,"student");
        String type = option(input,"kind","leave","makeup","roster");
        String lesson = null, section = null;
        if (!type.equals("roster")) {
            lesson = required(input,"lesson",36);
            var row = access.lesson(user,lesson,false);
            section = string(row,"section_id");
            if (db.count("SELECT COUNT(*) FROM requests WHERE user_id=? AND kind=? AND lesson_id=? AND state='pending'",user.id(),type,lesson) > 0) {
                throw bad("这节课已有同类型申请在处理中");
            }
        }
        db.exec("INSERT INTO requests(id,section_id,lesson_id,user_id,kind,body) VALUES(?,?,?,?,?,?)",
            Db.id(),section,lesson,user.id(),type,required(input,"body",1200));
        return Map.of("ok",true);
    }

    @PostMapping("/requests/{id}/resolve")
    @Transactional
    Map<String,Object> resolve(HttpServletRequest req,@PathVariable String id,@RequestBody Map<String,Object> values) {
        var actor = access.role(req,"teacher");
        var record = exists(db.one("SELECT * FROM requests WHERE id=? AND kind<>'roster' FOR UPDATE",id));
        String section = string(record,"section_id");
        access.section(actor,section,true);
        if (!"pending".equals(record.get("state"))) throw bad("申请已处理");
        String status = option(values,"state","approved","rejected");
        db.exec("UPDATE requests SET state=?,answer=? WHERE id=?",status,required(values,"answer",700),id);
        String receiver = string(record,"user_id");
        if (status.equals("approved")) {
            var person = exists(db.one("SELECT p.id FROM people p JOIN users u ON u.email=p.email AND u.role=p.kind WHERE u.id=?",receiver));
            access.enrollment(section,string(person,"id"));
            Attendance.set(db,string(record,"lesson_id"),string(person,"id"),"leave".equals(record.get("kind"))?"excused":"present","申请通过");
        }
        db.notifyUser(receiver,"考勤申请有更新","#requests");
        db.audit(actor.id(),"处理考勤申请",id+" · "+status);
        return Map.of("ok",true);
    }

    private void notifyPerson(String person, String title, String link) {
        var user = db.one("SELECT u.id FROM users u JOIN people p ON p.email=u.email AND p.kind=u.role WHERE p.id=? AND u.active=TRUE",person);
        if (user != null) db.notifyUser(string(user,"id"),title,link);
    }
}
