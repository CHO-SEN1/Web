package org.campusflow;

import static org.campusflow.Inputs.string;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class SchoolSeed {
    static final String INITIAL_PASSWORD = "@Web123456";
    private static final String[] TEACHERS = {"文博", "静怡", "志远", "嘉宁", "慧敏"};
    private static final String[] STUDENTS = {"晨曦", "思远", "雨桐", "嘉乐", "子涵", "若溪", "明宇", "安琪", "宇轩", "悦然"};
    private static final String[] COURSES = {"高等数学", "大学英语", "计算机基础", "学术写作", "大学物理"};
    private final Db db;

    SchoolSeed(Db db) { this.db = db; }

    static String teacher(Schools.School school, int number) { return school.surname() + TEACHERS[number]; }
    static String student(Schools.School school, int number) { return school.surname() + STUDENTS[number]; }

    @Transactional
    public void install(Schools.School school) {
        db.exec("INSERT INTO schools(id,name) VALUES(?,?) ON DUPLICATE KEY UPDATE name=VALUES(name)",school.id(),school.name());
        if (db.one("SELECT name FROM app_settings WHERE name='school_seed_v1'") != null) return;

        var admin = db.one("SELECT id FROM users WHERE role='admin' ORDER BY created,id LIMIT 1");
        if (admin == null) {
            user("seed-admin", email(school, "admin"), "admin", "admin");
        } else {
            db.exec("UPDATE users SET name='admin',password=?,active=TRUE WHERE id=?",
                Auth.password(INITIAL_PASSWORD), admin.get("id"));
            db.exec("DELETE FROM remember_tokens WHERE user_id=?", admin.get("id"));
        }

        String prefix = "S" + school.id();
        String seed = "seed-" + school.id() + "-";
        String term = seed + "term";
        String cohort = prefix + " 学习一班";
        LocalDate monday = Db.today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        db.exec("INSERT INTO terms(id,name,begins,ends) VALUES(?,?,?,?)",term,school.name() + " · 示例学期",
            monday.minusWeeks(2), monday.plusWeeks(16).minusDays(1));
        if (db.one("SELECT name FROM app_settings WHERE name='current_term'") == null) {
            db.exec("INSERT INTO app_settings(name,setting_value) VALUES('current_term',?)",term);
        }
        db.exec("INSERT INTO cohorts(id,name,year_label) VALUES('seed-cohort',?,'示例年级')", cohort);
        for (int i=0; i<COURSES.length; i++) {
            String number = number(i), person = seed + "t-" + number;
            addPerson(school, person, "teacher", prefix + "T" + number, teacher(school, i), "");
            String course = seed + "course-" + number, section = seed + "section-" + number;
            String room = "教学楼 " + (201+i) + " 室";
            LocalTime starts = LocalTime.of(9+(i%2)*5,0);
            LocalTime finishes = starts.plusMinutes(90);
            db.exec("INSERT INTO courses(id,code,title,description) VALUES(?,?,?,?)",course,prefix+"C"+number,COURSES[i],"预置教学课程");
            db.exec("INSERT INTO classrooms(id,name,location) VALUES(?,?,?)","seed-room-"+number,room,"教学楼二层");
            db.exec("""
                INSERT INTO sections(id,course_id,term_id,code,teacher_id,cohort,weekday,starts,finishes,room)
                VALUES(?,?,?,?,?,?,?,?,?,?)
                """,section,course,term,prefix+"J"+number,person,cohort,i+1,starts,finishes,room);
            db.exec("INSERT INTO lessons(id,section_id,title,held_on,agenda) VALUES(?,?,?,?,?)",
                seed+"lesson-"+number,section,COURSES[i]+" · 课程导学",monday.plusWeeks(1).plusDays(i),"教学计划与课程概览");
        }

        for (int i=0; i<STUDENTS.length; i++) {
            String number = number(i), person = seed + "s-" + number;
            addPerson(school,person,"student",prefix+"X"+number,student(school,i),cohort);
            for (int offset=0;offset<3;offset++) {
                String section=seed+"section-"+number((i+offset)%COURSES.length);
                db.exec("INSERT INTO enrollments(section_id,student_id) VALUES(?,?)",section,person);
            }
        }
        db.exec("INSERT INTO app_settings(name,setting_value) VALUES('school_seed_v1',?)",school.id());
    }

    private void addPerson(Schools.School school, String person, String role, String code, String name, String cohort) {
        String address=email(school, person);
        db.exec("INSERT INTO people(id,kind,code,name,email,cohort) VALUES(?,?,?,?,?,?)",person,role,code,name,address,cohort);
        user("u-"+person,address,name,role);
    }

    private void user(String id,String email,String name,String role) {
        db.exec("INSERT INTO users(id,email,name,password,role) VALUES(?,?,?,?,?)",
            id,email,name,Auth.password(INITIAL_PASSWORD),role);
    }

    private static String email(Schools.School school, String name) {
        return name + "@school-" + school.id() + ".campusflow.invalid";
    }

    private static String number(int index) { return String.format(Locale.ROOT,"%02d",index+1); }
}
