package org.campusflow;

import static org.campusflow.Inputs.string;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class SchoolTeachingSeed {
    private static final String MARKER = "school_teaching_seed_v1";
    private final Db db;
    private final Decks decks;
    private final FilesStore files;

    SchoolTeachingSeed(Db db, Decks decks, FilesStore files) {
        this.db = db;
        this.decks = decks;
        this.files = files;
    }

    @Transactional
    public void install(Schools.School school) {
        db.one("SELECT name FROM app_settings WHERE name='school_seed_v1' FOR UPDATE");
        if (db.one("SELECT name FROM app_settings WHERE name=?", MARKER) != null) return;

        String base = "seed-" + school.id() + "-";
        var sections = db.list(Access.SECTIONS + """
            WHERE s.id LIKE ? AND s.teacher_id LIKE ? AND s.archived=FALSE
            ORDER BY s.weekday
            """, base + "section-%", base + "t-%");
        int populated = 0;
        for (var section : sections) {
            var course = TeachingExamples.BY_COURSE.get(string(section, "title"));
            if (course != null && populate(school, base, section, course)) populated++;
        }

        if (populated == 0) return;
        period("seed-am-slot", "上午 09:00–10:30", "09:00", "10:30");
        period("seed-pm-slot", "下午 14:00–15:30", "14:00", "15:30");
        var admin = db.one("SELECT id FROM users WHERE role='admin' LIMIT 1");
        db.audit(admin == null ? null : string(admin,"id"), "生成校园教学样例",
            "补齐 " + populated + " 个教学班的课次、资源、作业、考勤、反馈和问答");
        db.exec("INSERT INTO app_settings(name,setting_value) VALUES(?,?)", MARKER, school.id());
    }

    private void period(String id, String name, String start, String finish) {
        if (db.one("SELECT id FROM periods WHERE id=? OR name=?", id, name) != null) return;
        db.exec("INSERT INTO periods(id,name,starts,finishes) VALUES(?,?,?,?)",
            id, name, LocalTime.parse(start), LocalTime.parse(finish));
    }

    private boolean populate(Schools.School school, String base, Map<String,Object> section, TeachingExamples.Course course) {
        String sectionId = string(section,"id");
        String number = sectionId.substring((base + "section-").length());
        String key = "teaching-" + school.id() + "-" + number;
        var now = Db.now().withNano(0);
        var begins = LocalDate.parse(string(section,"begins"));
        var ends = LocalDate.parse(string(section,"ends"));
        var starts = LocalTime.parse(string(section,"starts"));
        var finishes = LocalTime.parse(string(section,"finishes"));
        var weekday = DayOfWeek.of(((Number)section.get("weekday")).intValue());
        var today = now.toLocalDate();
        var recent = today.with(TemporalAdjusters.previousOrSame(weekday));
        if (!recent.atTime(finishes).isBefore(now)) recent = recent.minusWeeks(1);
        var earlier = recent.minusWeeks(1);
        var next = today.with(TemporalAdjusters.nextOrSame(weekday));
        if (!next.atTime(starts).isAfter(now)) next = next.plusWeeks(1);
        var later = next.plusWeeks(1);
        if (earlier.isBefore(begins) || later.isAfter(ends)) return false;
        if (occupied(sectionId,recent) || occupied(sectionId,earlier)
            || adjusted(sectionId,earlier) || adjusted(sectionId,recent)) return false;

        var teacher = db.one("""
            SELECT u.id FROM people p JOIN users u ON u.email=p.email AND u.role='teacher' WHERE p.id=?
            """, section.get("teacher_id"));
        if (teacher == null) return false;
        String author = string(teacher,"id");
        var students = db.list("""
            SELECT p.id,u.id AS user_id FROM enrollments e JOIN people p ON p.id=e.student_id
            JOIN users u ON u.email=p.email AND u.role='student'
            WHERE e.section_id=? AND p.id LIKE ? AND p.archived=FALSE ORDER BY p.code
            """,sectionId,base + "s-%");
        if (students.size() < 3) return false;

        var units = course.units();
        String earlierId = key + "-l1";
        String recentId = key + "-l2";
        String nextId = base + "lesson-" + number;
        var placeholder = db.one("SELECT id,title,agenda,state,deck_id FROM lessons WHERE id=?",nextId);
        boolean canReuse = placeholder != null
            && (string(section,"title") + " · 课程导学").equals(placeholder.get("title"))
            && "教学计划与课程概览".equals(placeholder.get("agenda"))
            && "planned".equals(placeholder.get("state")) && placeholder.get("deck_id") == null;
        if (!canReuse) nextId = key + "-l3";
        boolean nextAvailable = !adjusted(sectionId,next)
            && db.count("SELECT COUNT(*) FROM lessons WHERE section_id=? AND held_on=? AND id<>?",sectionId,next,nextId) == 0;

        String previousDeck = addMaterials(school,sectionId,key+"-deck2",author,units.get(1),course.reviewWork());
        String nextDeck = nextAvailable ? addMaterials(school,sectionId,key+"-deck3",author,units.get(2),course.previewWork()) : null;
        lesson(earlierId,sectionId,units.get(0),earlier,null,true);
        lesson(recentId,sectionId,units.get(1),recent,previousDeck,true);
        if (nextAvailable) {
            if (canReuse) {
                var unit = units.get(2);
                db.exec("UPDATE lessons SET title=?,held_on=?,agenda=?,deck_id=? WHERE id=?",
                    unit.title(),next,agenda(unit),nextDeck,nextId);
            } else lesson(nextId,sectionId,units.get(2),next,nextDeck,false);
        }
        if (!occupied(sectionId,later) && !adjusted(sectionId,later)) {
            lesson(key+"-l4",sectionId,units.get(3),later,null,false);
            if ("01".equals(number)) addScheduleExample(key,section,later,starts,finishes,author);
        }

        for (int i=0;i<course.discussions().size();i++) {
            var discussion = course.discussions().get(i);
            String question = key + "-q" + (i+1);
            db.exec("INSERT INTO questions(id,section_id,user_id,body,personal,answer,created) VALUES(?,?,?,?,?,?,?)",
                question,sectionId,students.get(i).get("user_id"),discussion.question(),i==2,discussion.answer(),recent.atTime(finishes).minusMinutes(6-i));
            db.exec("INSERT INTO question_lessons(question_id,lesson_id) VALUES(?,?)", question,recentId);
        }

        String topic = key + "-topic";
        db.exec("INSERT INTO lesson_topics(id,lesson_id,title,page_no) VALUES(?,?,?,?)",topic,recentId,units.get(1).title(),2);
        if (nextAvailable) {
            db.exec("INSERT INTO lesson_topics(id,lesson_id,title,page_no) VALUES(?,?,?,?)",
                key+"-next-topic",nextId,units.get(2).title(),2);
            db.exec("INSERT INTO topic_reviews(topic_id,target_lesson,resolved) VALUES(?,?,FALSE)",topic,nextId);
            db.exec("INSERT INTO review_items(id,section_id,source_lesson,page_no,target_lesson,resolved) VALUES(?,?,?,?,?,FALSE)",
                key+"-review",sectionId,recentId,2,nextId);
        }
        coursework(key,sectionId,author,course,students,recent,next,starts,finishes,now);
        attendance(key,sectionId,students,earlierId,recentId,nextAvailable?nextId:null,earlier,recent,starts,finishes,course,topic);
        String note = "请先阅读《" + units.get(2).title() + "》，带一道不确定的题来课堂。";
        if (nextAvailable) note = next + " " + starts + "–" + finishes + "，" + section.get("room") + "。" + note;
        db.exec("INSERT INTO announcements(id,section_id,author_id,title,body,created) VALUES(?,?,?,?,?,?)",
            key+"-notice",sectionId,author,"课前准备 · " + units.get(2).title(),note,now.minusMinutes(10));
        db.notifyUser(author, string(section,"title")+" · 有待批作业与课程提问", "#course/"+sectionId+"/work");
        return true;
    }

    private boolean adjusted(String section, LocalDate date) {
        return db.one("SELECT id FROM schedule_changes WHERE section_id=? AND (original_on=? OR held_on=?) LIMIT 1",
            section,date,date) != null;
    }

    private void addScheduleExample(String key, Map<String,Object> section, LocalDate date,
            LocalTime regularStart, LocalTime regularFinish, String teacher) {
        String id=string(section,"id");
        var starts=regularStart.plusHours(2);
        var finishes=regularFinish.plusHours(2);
        if (finishes.isBefore(starts)) return;
        if (db.count("""
            SELECT COUNT(*) FROM sections WHERE id<>? AND archived=FALSE AND weekday=?
                AND starts<? AND finishes>?
            """,id,date.getDayOfWeek().getValue(),finishes,starts)>0
            || db.count("SELECT COUNT(*) FROM schedule_changes WHERE held_on=? AND starts<? AND finishes>?",
                date,finishes,starts)>0) return;
        db.exec("""
            INSERT INTO schedule_changes(id,section_id,original_on,held_on,starts,finishes,room,teacher_id,reason)
            VALUES(?,?,?,?,?,?,?,?,?)
            """,key+"-change",id,date,date,starts,finishes,section.get("room"),section.get("teacher_id"),
            "原时段教室设备维护，本次课程同日顺延两小时。");
        db.notifySection(id,"调课通知 · " + section.get("title"),"#schedule");
        db.notifyUser(teacher,"授课时间调整 · " + section.get("title"),"#schedule");
    }

    private boolean occupied(String section, LocalDate date) {
        return db.one("SELECT id FROM lessons WHERE section_id=? AND held_on=? LIMIT 1",section,date) != null;
    }

    private void lesson(String id,String section,TeachingExamples.Unit unit,LocalDate day,String deck,boolean ended) {
        String progress = ended ? "已完成课堂讲解和例题，学生可根据课次内容复习。" : "";
        db.exec("INSERT INTO lessons(id,section_id,title,held_on,agenda,progress,deck_id,state) VALUES(?,?,?,?,?,?,?,?)",
            id,section,unit.title(),day,agenda(unit),progress,deck,ended?"ended":"planned");
    }

    private static String agenda(TeachingExamples.Unit unit) {
        return "学习目标：" + unit.objective() + "\n课堂示例：" + unit.example();
    }

    private void coursework(String key,String section,String author,TeachingExamples.Course course,List<Map<String,Object>> students,
            LocalDate recent,LocalDate next,LocalTime starts,LocalTime finishes,LocalDateTime now) {
        String reviewed=key+"-a1", preview=key+"-a2";
        LocalDateTime oldClock=recent.atTime(finishes);
        db.exec("INSERT INTO assignments(id,section_id,title,body,deadline,max_score,allow_late) VALUES(?,?,?,?,?,100,FALSE)",
            reviewed,section,course.units().get(1).title()+" · 随堂练习",course.reviewWork(),oldClock);
        db.exec("INSERT INTO assignments(id,section_id,title,body,deadline,max_score,allow_late) VALUES(?,?,?,?,?,100,FALSE)",
            preview,section,course.units().get(2).title()+" · 预习作业",course.previewWork(),next.atTime(starts));
        db.exec("INSERT INTO assignment_rules(assignment_id,resubmit) VALUES(?,TRUE)",preview);

        String previewSubmission=course.previewAnswer();
        int firstToSubmit=(Integer.parseInt(key.substring(key.lastIndexOf('-')+1))-1)%students.size();
        for (int i=0;i<students.size();i++) {
            var student=students.get(i);
            String person=string(student,"id"),user=string(student,"user_id");
            int mark=83+(i*3)%14;
            submission(reviewed,person,course.sampleAnswer(),"graded",oldClock.minusMinutes(8+i),mark,
                i%2==0?"主要步骤正确。整理成两三句写明推理依据。":"结论正确。下一次请保留中间步骤，便于核对。");
            int stage=Math.floorMod(i-firstToSubmit,students.size());
            if (stage==0) submission(preview,person,previewSubmission,"submitted",now.minusMinutes(5),null,"");
            if (stage==1) submission(preview,person,previewSubmission,"draft",null,null,"");
            if (stage==2) submission(preview,person,previewSubmission,"returned",now.minusMinutes(22),null,course.revision());
            if (db.one("SELECT student_id FROM grades WHERE section_id=? AND student_id=?",section,person)==null
             && db.one("SELECT student_id FROM grade_publications WHERE section_id=? AND student_id=?",section,person)==null) {
                db.exec("INSERT INTO grades(section_id,student_id,score,published) VALUES(?,?,?,TRUE)",section,person,mark);
                db.exec("INSERT INTO grade_publications(section_id,student_id,score) VALUES(?,?,?)",section,person,mark);
                db.exec("INSERT INTO grade_changes(id,section_id,student_id,actor,score_after,created) VALUES(?,?,?,?,?,?)",
                    key+"-grade-"+i,section,person,author,mark,oldClock);
            }
            db.notifyUser(user,course.units().get(2).title()+" · 预习作业已发布","#assignment/"+preview);
            db.notifyUser(user,course.units().get(1).title()+" · 练习已批阅","#assignment/"+reviewed);
        }
    }

    private void submission(String assignment,String student,String body,String state,LocalDateTime time,Integer score,String comment) {
        db.exec("INSERT INTO submissions(assignment_id,student_id,body,state,submitted,score,comment_text) VALUES(?,?,?,?,?,?,?)",
            assignment,student,body,state,time,score,comment);
    }

    private void attendance(String key,String section,List<Map<String,Object>> students,String earlierId,String recentId,
            String nextId,LocalDate earlier,LocalDate recent,LocalTime starts,LocalTime finishes,TeachingExamples.Course course,String topic) {
        int excusedIndex=students.size()-1;
        for (int i=0;i<students.size();i++) {
            var student=students.get(i);
            String person=string(student,"id");
            recordAttendance(earlierId,person,"present",i==1?"课后登记，补签通过":"按时签到",earlier.atTime(starts));
            boolean excused=i==excusedIndex;
            boolean late=i==4 && !excused;
            recordAttendance(recentId,person,excused?"excused":late?"late":"present",
                excused?"课前已获准请假":late?"上课后到场，由任课教师登记":"按时签到",
                recent.atTime(starts).plusMinutes(late?8:0));
            if(!excused) {
                var question=course.discussions().get(i%course.discussions().size()).question();
                String rating=i==0?"unsure":i==1?"practice":"got_it";
                db.exec("INSERT INTO topic_votes(topic_id,student_id,rating,note,pinned,updated) VALUES(?,?,?,?,?,?)",
                    topic,person,rating,i<=1?question:"",i<=1,recent.atTime(finishes));
                if(i<=1) db.exec("INSERT INTO feedback(lesson_id,page_no,student_id,x,y,note,created) VALUES(?,2,?,?,?,?,?)",
                    recentId,person,0.30+0.14*i,0.50+0.12*i,question,recent.atTime(finishes).minusMinutes(12));
            }
        }
        db.exec("INSERT INTO requests(id,section_id,lesson_id,user_id,kind,body,state,answer,created) VALUES(?,?,?,?,?,?,?,?,?)",
            key+"-makeup",section,earlierId,students.get(1).get("user_id"),"makeup","课堂已经到场，网络切换时没有提交签到，申请补签。",
            "approved","已核对课堂记录，同意补签。",earlier.atTime(finishes));
        db.exec("INSERT INTO requests(id,section_id,lesson_id,user_id,kind,body,state,answer,created) VALUES(?,?,?,?,?,?,?,?,?)",
            key+"-oldleave",section,recentId,students.get(excusedIndex).get("user_id"),"leave","预约的检查与本次课重叠，计划用课件补上课堂内容。",
            "approved","同意。请在课后查看讲义并完成随堂练习。",recent.minusDays(1).atTime(18,0));
        if (nextId!=null) {
            db.exec("INSERT INTO requests(id,section_id,lesson_id,user_id,kind,body,state,created) VALUES(?,?,?,?,?,?,?,?)",
                key+"-leave",section,nextId,students.get(2).get("user_id"),"leave","下节课和学院实验室的必修培训冲突，申请请假并自学课件。",
                "pending",Db.now().minusMinutes(15));
        }
    }

    private void recordAttendance(String lesson,String student,String state,String reason,LocalDateTime time) {
        db.exec("INSERT INTO attendance(lesson_id,student_id,state,reason,updated) VALUES(?,?,?,?,?)",
            lesson,student,state,reason,time);
    }

    private String addMaterials(Schools.School school,String section,String id,String user,TeachingExamples.Unit unit,String exercise) {
        try (var deck=new XMLSlideShow();var bytes=new ByteArrayOutputStream()) {
            deck.setPageSize(new Dimension(1280,720));
            slide(deck,school.name(),unit.title(),"学习目标",unit.objective());
            slide(deck,school.name(),unit.title(),"课堂示例",unit.example());
            slide(deck,school.name(),unit.title(),"练习与讨论",exercise);
            int pages=decks.render(id,deck);
            String filename=unit.title()+".pptx";
            db.exec("INSERT INTO decks(id,section_id,name,pages) VALUES(?,?,?,?)",id,section,filename,pages);
            deck.write(bytes);
            files.saveTeachingMaterial(id+"-file",filename,user,bytes.toByteArray());
            db.exec("INSERT INTO resources(id,section_id,chapter,title,media_id) VALUES(?,?,?,?,?)",
                id+"-resource",section,unit.title(),"课堂课件",id+"-file");
            String handout=unit.title()+"\n\n"+agenda(unit)+"\n\n练习："+exercise+"\n";
            files.saveTeachingMaterial(id+"-notes",unit.title()+" · 讲义.txt",user,handout.getBytes(StandardCharsets.UTF_8));
            db.exec("INSERT INTO resources(id,section_id,chapter,title,media_id) VALUES(?,?,?,?,?)",
                id+"-handout",section,unit.title(),"讲义与练习",id+"-notes");
            return id;
        } catch (IOException e) {
            throw new UncheckedIOException("无法生成 "+unit.title()+" 的教学课件",e);
        }
    }

    private static void slide(XMLSlideShow show,String school,String title,String category,String text) {
        var slide=show.createSlide();
        slide.getBackground().setFillColor(new Color(240,248,245));
        addText(slide,school + "  /  CampusFlow",62,58,1140,65,26,new Color(14,113,103));
        addText(slide,title,62,150,1140,110,61,new Color(26,48,61));
        addText(slide,category,64,301,1120,60,34,new Color(14,113,103));
        addText(slide,text,62,380,1140,240,43,new Color(26,48,61));
    }

    private static void addText(XSLFSlide slide,String text,double left,double top,double width,double height,double size,Color color) {
        var box=slide.createTextBox();
        box.setAnchor(new Rectangle2D.Double(left,top,width,height));
        var run=box.addNewTextParagraph().addNewTextRun();
        run.setFontFamily("Microsoft YaHei");
        run.setFontSize(size);
        run.setFontColor(color);
        run.setText(text);
    }
}
