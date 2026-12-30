package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * 课堂互动与随堂测验接口
 */
@RestController
@RequestMapping("/api")
class ClassroomTools {

    private final Access access;
    private final Db db;

    ClassroomTools(Access access, Db db) {
        this.access = access;
        this.db = db;
    }

    /**
     * 获取当前课堂的问题列表
     */
    @GetMapping("/live/{id}/questions")
    Map<String, Object> questions(
            HttpServletRequest req,
            @PathVariable String id) {

        var user = access.actor(req);
        access.lesson(user, id, false);

        Map<String, Object> result = new LinkedHashMap<>();

        if (user.is("teacher")) {
            result.put("items", db.list("""
                SELECT q.id,q.body,q.answer,q.personal,q.created,
                       u.name AS student_name,
                       CASE WHEN q.answer='' THEN 'pending'
                            ELSE 'answered' END AS state
                FROM questions q
                JOIN users u ON u.id=q.user_id
                JOIN question_lessons ql ON ql.question_id=q.id
                WHERE ql.lesson_id=?
                ORDER BY q.created DESC
                """, id));

        } else if (user.is("student")) {
            result.put("items", db.list("""
                SELECT q.id,q.body,q.answer,q.personal,q.created,
                       u.name AS student_name,
                       CASE WHEN q.answer='' THEN 'pending'
                            ELSE 'answered' END AS state
                FROM questions q
                JOIN users u ON u.id=q.user_id
                JOIN question_lessons ql ON ql.question_id=q.id
                WHERE ql.lesson_id=?
                  AND (q.personal=FALSE OR q.user_id=?)
                ORDER BY q.created DESC
                """, id, user.id()));

        } else {
            result.put("items", List.of());
        }

        return result;
    }

    /**
     * 学生提交课堂问题
     */
    @PostMapping("/live/{id}/questions")
    @Transactional
    Map<String, Object> ask(
            HttpServletRequest req,
            @PathVariable String id,
            @RequestBody Map<String, Object> input) {

        var user = access.role(req, "student");
        var lesson = access.lesson(user, id, false);

        if (!"live".equals(lesson.get("state"))) {
            throw bad("请在课堂进行时提交问题");
        }

        String body = required(input, "body", 1200);
        boolean personal = flag(input, "personal");

        String questionId = Db.id();

        db.exec("""
            INSERT INTO questions(
                id,section_id,user_id,body,personal
            ) VALUES(?,?,?,?,?)
            """,
                questionId,
                lesson.get("section_id"),
                user.id(),
                body,
                personal
        );

        db.exec("""
            INSERT INTO question_lessons(question_id,lesson_id)
            VALUES(?,?)
            """, questionId, id);

        // 通知本课程教师
        db.exec("""
            INSERT INTO notifications(id,user_id,title,link)
            SELECT UUID(),u.id,'课堂收到新的学生提问',?
            FROM sections s
            JOIN people p ON p.id=s.teacher_id
            JOIN users u ON u.email=p.email AND u.role='teacher'
            WHERE s.id=?
            """, "#class/" + id, lesson.get("section_id"));

        return Map.of(
                "id", questionId,
                "ok", true
        );
    }

    /**
     * 教师回复学生问题
     */
    @PostMapping("/live/{id}/questions/{questionId}/answer")
    @Transactional
    Map<String, Object> answer(
            HttpServletRequest req,
            @PathVariable String id,
            @PathVariable String questionId,
            @RequestBody Map<String, Object> input) {

        var user = access.role(req, "teacher");
        var lesson = access.lesson(user, id, true);

        var question = exists(db.one("""
            SELECT q.id,q.user_id,q.section_id
            FROM questions q
            JOIN question_lessons ql ON ql.question_id=q.id
            WHERE q.id=? AND ql.lesson_id=?
            """, questionId, id));

        if (!string(lesson, "section_id")
                .equals(string(question, "section_id"))) {
            throw forbidden();
        }

        String answer = required(input, "answer", 2000);

        db.exec(
                "UPDATE questions SET answer=? WHERE id=?",
                answer,
                questionId
        );

        db.notifyUser(
                string(question, "user_id"),
                "老师回复了你的课堂问题",
                "#class/" + id
        );

        return Map.of("ok", true);
    }

    /**
     * 获取当前课堂的随堂测验
     */

    @GetMapping("/live/{id}/quizzes")
    Map<String, Object> quizzes(
            HttpServletRequest req,
            @PathVariable String id) {

        var user = access.actor(req);
        access.lesson(user, id, false);

        boolean teacher = user.is("teacher");
        String person = user.is("student")
                ? access.person(user)
                : "";

        List<Map<String, Object>> rows;

        if (teacher) {

            rows = db.list("""
            SELECT q.id,q.question,
                   q.option_a,q.option_b,
                   q.option_c,q.option_d,
                   q.correct_option,q.explanation,
                   q.state,q.created,
                   COUNT(a.student_id) AS answer_count,
                   SUM(
                       CASE WHEN a.is_correct=TRUE
                            THEN 1 ELSE 0 END
                   ) AS correct_count
            FROM lesson_quizzes q
            LEFT JOIN lesson_quiz_answers a
                ON a.quiz_id=q.id
            WHERE q.lesson_id=?
            GROUP BY q.id
            ORDER BY q.created DESC
            """, id);

            // 为教师端补充每个学生的具体答题记录
            List<Map<String, Object>> result = new java.util.ArrayList<>();

            for (Map<String, Object> quiz : rows) {

                Map<String, Object> item =
                        new LinkedHashMap<>(quiz);

                List<Map<String, Object>> details = db.list("""
                SELECT
                    p.name AS student_name,
                    p.code AS student_code,
                    a.selected_option,
                    a.is_correct,
                    a.submitted_at
                FROM lesson_quiz_answers a
                JOIN people p
                    ON p.id=a.student_id
                WHERE a.quiz_id=?
                ORDER BY p.code
                """, quiz.get("id"));

                item.put("answer_details", details);

                result.add(item);
            }

            return Map.of("items", result);

        } else {

            rows = db.list("""
            SELECT q.id,q.question,
                   q.option_a,q.option_b,
                   q.option_c,q.option_d,
                   q.state,q.created,
                   a.selected_option,
                   a.submitted_at,

                   CASE
                       WHEN q.state='closed'
                       THEN a.is_correct
                       ELSE NULL
                   END AS is_correct,

                   CASE
                       WHEN q.state='closed'
                       THEN q.correct_option
                       ELSE NULL
                   END AS correct_option,

                   CASE
                       WHEN q.state='closed'
                       THEN q.explanation
                       ELSE ''
                   END AS explanation

            FROM lesson_quizzes q
            LEFT JOIN lesson_quiz_answers a
                ON a.quiz_id=q.id
                AND a.student_id=?

            WHERE q.lesson_id=?
              AND q.state<>'draft'

            ORDER BY q.created DESC
            """, person, id);
        }

        return Map.of("items", rows);
    }


    /**
     * 教师创建随堂测验
     */
    @PostMapping("/live/{id}/quizzes")
    @Transactional
    Map<String, Object> createQuiz(
            HttpServletRequest req,
            @PathVariable String id,
            @RequestBody Map<String, Object> input) {

        var user = access.role(req, "teacher");
        var lesson = access.lesson(user, id, true);

        if ("ended".equals(lesson.get("state"))) {
            throw bad("课堂已结束，不能新增随堂测验");
        }

        String question = required(input, "question", 1000);

        String a = required(input, "optionA", 300);
        String b = required(input, "optionB", 300);
        String c = required(input, "optionC", 300);
        String d = required(input, "optionD", 300);

        int correct = integer(input, "correctOption", 1, 4);

        String explanation = text(input, "explanation", 1200);

        String quizId = Db.id();

        db.exec("""
            INSERT INTO lesson_quizzes(
                id,lesson_id,question,
                option_a,option_b,option_c,option_d,
                correct_option,explanation,state
            )
            VALUES(?,?,?,?,?,?,?,?,?,'draft')
            """,
                quizId,
                id,
                question,
                a,
                b,
                c,
                d,
                correct,
                explanation
        );

        return Map.of(
                "id", quizId,
                "ok", true
        );
    }

    /**
     * 教师发布随堂测验
     */
    @PostMapping("/live/{id}/quizzes/{quizId}/publish")
    @Transactional
    Map<String, Object> publishQuiz(
            HttpServletRequest req,
            @PathVariable String id,
            @PathVariable String quizId) {

        var user = access.role(req, "teacher");
        var lesson = access.lesson(user, id, true);

        if (!"live".equals(lesson.get("state"))) {
            throw bad("请先开始课堂，再发布随堂测验");
        }

        int updated = db.exec("""
            UPDATE lesson_quizzes
            SET state='open',
                published_at=CURRENT_TIMESTAMP
            WHERE id=? AND lesson_id=? AND state='draft'
            """, quizId, id);

        if (updated == 0) {
            throw bad("测验不存在或已经发布");
        }

        return Map.of("ok", true);
    }

    /**
     * 教师结束随堂测验
     */
    @PostMapping("/live/{id}/quizzes/{quizId}/close")
    @Transactional
    Map<String, Object> closeQuiz(
            HttpServletRequest req,
            @PathVariable String id,
            @PathVariable String quizId) {

        var user = access.role(req, "teacher");
        access.lesson(user, id, true);

        int updated = db.exec("""
            UPDATE lesson_quizzes
            SET state='closed',
                closed_at=CURRENT_TIMESTAMP
            WHERE id=? AND lesson_id=? AND state='open'
            """, quizId, id);

        if (updated == 0) {
            throw bad("测验不存在或尚未开放");
        }

        return Map.of("ok", true);
    }

    /**
     * 学生提交随堂测验答案
     */
    @PostMapping("/live/{id}/quizzes/{quizId}/answer")
    @Transactional
    Map<String, Object> submitQuiz(
            HttpServletRequest req,
            @PathVariable String id,
            @PathVariable String quizId,
            @RequestBody Map<String, Object> input) {

        var user = access.role(req, "student");
        var lesson = access.lesson(user, id, false);

        if (!"live".equals(lesson.get("state"))) {
            throw bad("课堂已结束，不能提交测验");
        }

        String student = access.person(user);

        int selected = integer(input, "selectedOption", 1, 4);

        var quiz = exists(db.one("""
            SELECT id,state
            FROM lesson_quizzes
            WHERE id=? AND lesson_id=?
            """, quizId, id));

        if (!"open".equals(quiz.get("state"))) {
            throw bad("该测验当前未开放");
        }

        if (db.count("""
            SELECT COUNT(*)
            FROM lesson_quiz_answers
            WHERE quiz_id=? AND student_id=?
            """, quizId, student) > 0) {
            throw bad("你已经提交过这道题，不能重复作答");
        }

        db.exec("""
            INSERT INTO lesson_quiz_answers(
                quiz_id,student_id,selected_option,is_correct
            )
            SELECT ?,?,?,(?=correct_option)
            FROM lesson_quizzes
            WHERE id=?
            """,
                quizId,
                student,
                selected,
                selected,
                quizId
        );

        return Map.of("ok", true);
    }
}