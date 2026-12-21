package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
class Live {
    private final Access access;
    private final Db db;
    private final Decks decks;

    Live(Access access, Db db, Decks decks) { this.access = access; this.db = db; this.decks = decks; }

    @PostMapping("/sections/{section}/decks")
    Map<String, Object> upload(HttpServletRequest request, @PathVariable String section, @RequestParam MultipartFile file) throws IOException {
        access.section(access.actor(request), section, true);
        String id = Db.id();
        int pages = decks.upload(id, file);
        db.exec("INSERT INTO decks(id,section_id,name,pages) VALUES(?,?,?,?)", id, section, decks.filename(file), pages);
        return Map.of("id", id, "pages", pages);
    }

    @PostMapping("/sections/{section}/lessons")
    @Transactional
    Map<String, Object> newLesson(HttpServletRequest request, @PathVariable String section, @RequestBody Map<String, Object> input) {
        access.section(access.actor(request), section, true);
        String deck = chooseDeck(section, input);
        String id = Db.id();
        db.exec("INSERT INTO lessons(id,section_id,title,held_on,agenda,deck_id) VALUES(?,?,?,?,?,?)",
                id, section, required(input,"title",140), date(input,"date"),text(input,"agenda",3000),deck);
        db.exec("UPDATE review_items SET target_lesson=? WHERE section_id=? AND target_lesson IS NULL AND resolved=FALSE", id, section);
        db.exec("""
            UPDATE topic_reviews SET target_lesson=? WHERE target_lesson IS NULL AND resolved=FALSE
            AND topic_id IN (SELECT t.id FROM lesson_topics t JOIN lessons l ON l.id=t.lesson_id WHERE l.section_id=?)
            """,id,section);
        return Map.of("id", id);
    }

    @PostMapping("/live/{id}/edit")
    @Transactional
    Map<String, Object> edit(HttpServletRequest req, @PathVariable String id, @RequestBody Map<String, Object> input) {
        var lesson = access.lesson(access.actor(req), id, true);
        String deck = chooseDeck(string(lesson,"section_id"), input);
        if (!"planned".equals(lesson.get("state")) && !java.util.Objects.equals(deck, lesson.get("deck_id"))) {
            throw bad("开课后的课件需保留原版本，以便回看页面反馈");
        }
        db.exec("UPDATE lessons SET title=?,held_on=?,agenda=?,progress=?,deck_id=? WHERE id=?",
                required(input,"title",140), date(input,"date"),text(input,"agenda",3000),text(input,"progress",3000),deck,id);
        return Map.of("id",id);
    }

    private String chooseDeck(String section, Map<String, Object> input) {
        String deck = text(input,"deck",36);
        if (deck.isEmpty()) return null;
        exists(db.one("SELECT id FROM decks WHERE id=? AND section_id=?", deck, section));
        return deck;
    }

    @PostMapping("/live/{id}/status")
    @Transactional
    Map<String, Object> status(HttpServletRequest req, @PathVariable String id, @RequestBody Map<String, Object> input) {
        var lesson = access.lesson(access.actor(req), id, true);
        String section = string(lesson, "section_id");
        db.one("SELECT id FROM sections WHERE id=? FOR UPDATE", section);
        var current = exists(db.one("SELECT state,deck_id,attendance_until FROM lessons WHERE id=? FOR UPDATE", id));
        String action = option(input,"action","start","end");
        if (action.equals("start")) {
            if (current.get("deck_id") == null) throw bad("请在课次里选择课件");
            if ("ended".equals(current.get("state"))) throw bad("该课堂已结束，请新建课次");
            if (db.count("SELECT COUNT(*) FROM lessons WHERE section_id=? AND state='live' AND id<>?", section, id) > 0) {
                throw bad("请先结束这个教学班正在进行的课堂");
            }
            if ("planned".equals(current.get("state"))) {
                db.exec("UPDATE lessons SET state='live',page_no=1,revision=revision+1 WHERE id=?", id);
                db.notifySection(section, "课堂已开始 · " + lesson.get("title"), "#class/" + id);
            }
        } else {
            if ("live".equals(current.get("state")) && ((Number) current.get("attendance_until")).longValue() > 0) {
                Attendance.absent(db, id, section);
            }
            int updated=db.exec("UPDATE lessons SET state='ended',attendance_until=0,revision=revision+1 WHERE id=? AND state='live'", id);
            if (updated > 0) {
                db.exec("UPDATE lesson_stages SET state='completed',end_time=CURRENT_TIMESTAMP WHERE lesson_id=? AND state='active'",id);
                db.exec("UPDATE lesson_quizzes SET state='closed',closed_at=CURRENT_TIMESTAMP WHERE lesson_id=? AND state='open'",id);
            }
            if(updated>0 && db.count("SELECT COUNT(*) FROM lesson_topics WHERE lesson_id=?",id)>0) {
                db.notifySection(section,"课后反馈 · "+lesson.get("title"),"#topics/"+id);
            }
        }
        return Map.of("ok",true);
    }

    @PostMapping("/live/{id}/turn")
    Map<String, Object> turn(HttpServletRequest req, @PathVariable String id, @RequestBody Map<String, Object> input) {
        var lesson = access.lesson(access.actor(req), id, true);
        int max = pageCount(lesson);
        int page = integer(input,"page",1,max);
        int revision = integer(input,"revision",0,Integer.MAX_VALUE);
        int update = db.exec("UPDATE lessons SET page_no=?,revision=revision+1 WHERE id=? AND state='live' AND revision=?", page,id,revision);
        if (update == 0) throw bad("页面已更新，请稍候再翻页");
        return Map.of("page",page,"revision",revision + 1);
    }

    @GetMapping("/live/{id}")
    Map<String, Object> state(HttpServletRequest req, @PathVariable String id, @RequestParam(defaultValue="false") boolean projector) {
        var user = access.actor(req);
        var lesson = access.lesson(user,id,false);
        if ("planned".equals(lesson.get("state")) && user.is("student")) throw bad("老师尚未开始课堂");
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("lesson", lesson);
        response.put("stages", db.list("""
            SELECT id,title,description,objective,duration_minutes,stage_order,state,
                   start_time,end_time,
                   CASE WHEN start_time IS NULL THEN 0
                        ELSE TIMESTAMPDIFF(SECOND,start_time,COALESCE(end_time,CURRENT_TIMESTAMP)) END AS elapsed_seconds
            FROM lesson_stages WHERE lesson_id=? ORDER BY stage_order,id
            """, id));
        if (projector) return response;
        if (user.is("teacher")) {
            response.put("counts", db.list("SELECT page_no,COUNT(*) AS total FROM feedback WHERE lesson_id=? GROUP BY page_no ORDER BY page_no",id));
            response.put("marks", db.list("SELECT page_no,x,y,note,created FROM feedback WHERE lesson_id=? ORDER BY created DESC",id));
            response.put("review", db.list("SELECT page_no,resolved,target_lesson FROM review_items WHERE source_lesson=? ORDER BY page_no", id));
        } else if (user.is("student")) {
            String person = access.person(user);
            response.put("mine", db.list("SELECT page_no,x,y,note,created FROM feedback WHERE lesson_id=? AND student_id=? ORDER BY page_no", id,person));
            response.put("attendance", db.list("SELECT state FROM attendance WHERE lesson_id=? AND student_id=?",id,person));
        }
        return response;
    }

    @GetMapping("/live/{id}/slide/{number}")
    ResponseEntity<FileSystemResource> slide(HttpServletRequest req, @PathVariable String id, @PathVariable int number) {
        var user = access.actor(req);
        var lesson = access.lesson(user,id,false);
        if (user.is("student") && "planned".equals(lesson.get("state"))) throw forbidden();
        if (number < 1 || number > pageCount(lesson)) throw missing();
        var path = decks.page(string(lesson,"deck_id"),number);
        var resource = new FileSystemResource(path);
        if (!resource.exists()) throw missing();
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(resource);
    }

    @PostMapping("/live/{id}/feedback")
    @Transactional
    Map<String, Object> feedback(HttpServletRequest req, @PathVariable String id, @RequestBody Map<String,Object> input) {
        var user = access.role(req,"student");
        var lesson = access.lesson(user,id,false);
        var current = exists(db.one("SELECT state FROM lessons WHERE id=? FOR UPDATE",id));
        if (!"live".equals(current.get("state"))) throw bad("课堂已结束，反馈记录可在课后回看");
        String person = access.person(user);
        int page = integer(input,"page",1,pageCount(lesson));
        Double x = input.containsKey("x") ? number(input,"x",0,1).doubleValue() : null;
        Double y = input.containsKey("y") ? number(input,"y",0,1).doubleValue() : null;
        if ((x == null) != (y == null)) throw bad("标记位置需要两个坐标");
        String note = text(input,"note",360);
        db.exec("""
            INSERT INTO feedback(lesson_id,page_no,student_id,x,y,note) VALUES(?,?,?,?,?,?)
            ON DUPLICATE KEY UPDATE x=COALESCE(VALUES(x),x),y=COALESCE(VALUES(y),y),note=COALESCE(NULLIF(VALUES(note),''),note)
            """, id,page,person,x,y,note);
        return Map.of("page",page);
    }

    @GetMapping("/questions/mine")
    List<Map<String, Object>> myQuestions(HttpServletRequest req) {
        String person = access.person(access.role(req,"student"));
        return db.list("""
            SELECT f.page_no,f.note,f.x,f.y,f.created,l.id AS lesson,l.title,c.title AS course
            FROM feedback f JOIN lessons l ON l.id=f.lesson_id JOIN sections s ON s.id=l.section_id
            JOIN courses c ON c.id=s.course_id JOIN enrollments e ON e.section_id=s.id AND e.student_id=f.student_id
            WHERE f.student_id=? ORDER BY f.created DESC
            """,person);
    }

    @PostMapping("/live/{id}/review")
    @Transactional
    Map<String,Object> addReview(HttpServletRequest req, @PathVariable String id, @RequestBody Map<String,Object> input) {
        var lesson = access.lesson(access.actor(req),id,true);
        String section = string(lesson,"section_id");
        int page = integer(input,"page",1,pageCount(lesson));
        String selected = text(input,"target",36);
        var target = selected.isEmpty()
                ? db.one("SELECT id FROM lessons WHERE section_id=? AND state='planned' AND id<>? ORDER BY held_on LIMIT 1",section,id)
                : exists(db.one("SELECT id FROM lessons WHERE id=? AND section_id=? AND state='planned' AND id<>?",selected,section,id));
        db.exec("""
            INSERT INTO review_items(id,section_id,source_lesson,page_no,target_lesson) VALUES(?,?,?,?,?)
            ON DUPLICATE KEY UPDATE target_lesson=VALUES(target_lesson),resolved=FALSE
            """,Db.id(),section,id,page,target == null ? null : target.get("id"));
        return Map.of("queued",target == null);
    }

    @PostMapping("/review/{id}/done")
    Map<String,Object> finishReview(HttpServletRequest req, @PathVariable String id) {
        var item = exists(db.one("SELECT section_id FROM review_items WHERE id=?",id));
        access.section(access.actor(req),string(item,"section_id"),true);
        db.exec("UPDATE review_items SET resolved=TRUE WHERE id=?",id);
        return Map.of("ok",true);
    }

    /** 创建本节课的教学环节。教师可在课前备课时创建，也可在课堂中补充。 */
    @PostMapping("/live/{id}/stages")
    @Transactional
    Map<String,Object> createStage(HttpServletRequest req, @PathVariable String id,
                                   @RequestBody Map<String,Object> input) {
        access.lesson(access.actor(req),id,true);
        var lesson = exists(db.one("SELECT state FROM lessons WHERE id=? FOR UPDATE",id));
        if ("ended".equals(lesson.get("state"))) throw bad("课堂已结束，不能新增教学环节");
        int count = db.count("SELECT COUNT(*) FROM lesson_stages WHERE lesson_id=?",id);
        if (count >= 20) throw bad("每节课最多设置 20 个教学环节");
        String title = required(input,"title",140);
        String description = text(input,"description",1200);
        String objective = text(input,"objective",1000);
        int duration = integer(input,"duration",1,180);
        int order = integer(input,"order",1,20);
        if (db.count("SELECT COUNT(*) FROM lesson_stages WHERE lesson_id=? AND stage_order=?",id,order)>0)
            throw bad("该环节顺序已存在，请调整顺序");
        String stageId = Db.id();
        db.exec("""
            INSERT INTO lesson_stages(id,lesson_id,title,description,objective,duration_minutes,stage_order)
            VALUES(?,?,?,?,?,?,?)
            """,stageId,id,title,description,objective,duration,order);
        return Map.of("id",stageId);
    }

    /** 修改尚未开始的教学环节内容。已开始的环节保留过程记录，不允许覆盖。 */
    @PutMapping("/live/{id}/stages/{stageId}")
    @Transactional
    Map<String,Object> editStage(HttpServletRequest req, @PathVariable String id,
                                 @PathVariable String stageId,
                                 @RequestBody Map<String,Object> input) {
        access.lesson(access.actor(req),id,true);
        var lesson = exists(db.one("SELECT state FROM lessons WHERE id=? FOR UPDATE",id));
        if ("ended".equals(lesson.get("state"))) throw bad("课堂已结束，不能修改教学环节");
        var stage = exists(db.one("SELECT state FROM lesson_stages WHERE id=? AND lesson_id=?",stageId,id));
        if (!"pending".equals(stage.get("state"))) throw bad("已经开始或完成的环节不能修改，请保留原始教学记录");
        String title = required(input,"title",140);
        String description = text(input,"description",1200);
        String objective = text(input,"objective",1000);
        int duration = integer(input,"duration",1,180);
        int order = integer(input,"order",1,20);
        if (db.count("SELECT COUNT(*) FROM lesson_stages WHERE lesson_id=? AND stage_order=? AND id<>?",id,order,stageId)>0)
            throw bad("该环节顺序已存在，请调整顺序");
        db.exec("UPDATE lesson_stages SET title=?,description=?,objective=?,duration_minutes=?,stage_order=? WHERE id=? AND lesson_id=?",
                title,description,objective,duration,order,stageId,id);
        return Map.of("ok",true);
    }

    /** 开始或完成教学环节；同一节课同一时间只允许一个进行中的环节。 */
    @PostMapping("/live/{id}/stages/{stageId}/status")
    @Transactional
    Map<String,Object> stageStatus(HttpServletRequest req, @PathVariable String id,
                                   @PathVariable String stageId,
                                   @RequestBody Map<String,Object> input) {
        access.lesson(access.actor(req),id,true);
        var lesson = exists(db.one("SELECT state FROM lessons WHERE id=? FOR UPDATE",id));
        if (!"live".equals(lesson.get("state"))) throw bad("请先开始课堂，再操作教学环节");
        var stage = exists(db.one("SELECT state FROM lesson_stages WHERE id=? AND lesson_id=? FOR UPDATE",stageId,id));
        String action = option(input,"action","start","complete");
        if ("start".equals(action)) {
            if (!"pending".equals(stage.get("state"))) throw bad("该环节不是待开始状态");
            if (db.count("SELECT COUNT(*) FROM lesson_stages WHERE lesson_id=? AND state='active' AND id<>?",id,stageId)>0)
                throw bad("请先完成当前正在进行的教学环节");
            db.exec("UPDATE lesson_stages SET state='active',start_time=COALESCE(start_time,CURRENT_TIMESTAMP),end_time=NULL WHERE id=? AND lesson_id=?",stageId,id);
        } else {
            if (!"active".equals(stage.get("state"))) throw bad("只有正在进行的环节才能标记完成");
            db.exec("UPDATE lesson_stages SET state='completed',end_time=CURRENT_TIMESTAMP WHERE id=? AND lesson_id=?",stageId,id);
        }
        return Map.of("ok",true);
    }

    static int pageCount(Map<String,Object> lesson) {
        return lesson.get("pages") instanceof Number pages ? pages.intValue() : 0;
    }
}