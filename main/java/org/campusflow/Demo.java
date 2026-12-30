package org.campusflow;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import org.apache.poi.sl.usermodel.ShapeType;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class Demo {
    private final Db db;
    private final Decks decks;

    Demo(Db db,Decks decks) { this.db=db;this.decks=decks; }

    @Transactional
    public void install() throws IOException {
        if(db.one("SELECT id FROM users WHERE id='demo-admin'")!=null) return;
        String password=Auth.password("CampusFlow2026!");
        db.exec("INSERT INTO users(id,email,name,password,role) VALUES(?,?,?,?,?)","demo-admin","admin@campusflow.demo","教务管理员",password,"admin");
        db.exec("INSERT INTO users(id,email,name,password,role) VALUES(?,?,?,?,?)","demo-teacher","teacher@campusflow.demo","林知远",password,"teacher");
        db.exec("INSERT INTO users(id,email,name,password,role) VALUES(?,?,?,?,?)","demo-student","student@campusflow.demo","陈小满",password,"student");
        db.exec("""
            INSERT INTO people(id,kind,code,name,email,cohort,program) VALUES
            ('p-teacher','teacher','T1001','林知远','teacher@campusflow.demo','','计算机科学与技术'),
            ('p-student','student','20261001','陈小满','student@campusflow.demo','计算机 2601','计算机科学与技术'),
            ('p-student-2','student','20261002','周晴','zhou@campusflow.demo','计算机 2601','计算机科学与技术'),
            ('p-student-3','student','20261003','许一帆','xu@campusflow.demo','计算机 2601','计算机科学与技术')
            """);
        var today=Db.today();
        db.exec("INSERT INTO terms(id,name,begins,ends) VALUES('demo-term',?,?,?)","演示学期",today.minusWeeks(10),today.plusWeeks(8));
        classRow("python","CS101","Python 程序设计","递归、数据结构与编程实践。",today.getDayOfWeek().getValue(),"09:50","11:25","教学楼 A · 302");
        classRow("design","DS102","数据可视化","用清晰的图形表达数据和发现。",today.getDayOfWeek().getValue(),"14:00","15:35","实验楼 B · 204");
        classRow("web","CS203","Web 应用开发","构建面向真实场景的 Web 应用。",today.plusDays(1).getDayOfWeek().getValue(),"10:00","11:40","信息楼 · 205");
        db.exec("INSERT INTO enrollments(section_id,student_id) VALUES('python','p-student-2'),('python','p-student-3')");
        try (var ppt=new XMLSlideShow()) {
            ppt.setPageSize(new Dimension(1280,720));
            slide(ppt,"递归与调用栈","Python 程序设计","把一个问题拆成更小、结构相同的问题。","recursion(n)  →  recursion(n - 1)","本节课目标：识别递归出口，画出一次函数调用的执行顺序。");
            slide(ppt,"给递归一个出口","递归的两个条件","出口让递归在某个时刻停止。每次调用都应更接近这个出口。","if n <= 1: return 1","试着从 factorial(3) 开始，标出第一次返回发生在哪里。");
            slide(ppt,"从调用到返回","调用栈","每次调用会保存自己的参数。返回时，从最后一次调用开始清理。","factorial(3) → factorial(2) → factorial(1)","最后返回时，依次得到 1、2 和 6。");
            slide(ppt,"课堂练习","动手检验","输入 4 时，factorial 会被调用几次？","factorial(4)","找出每一层等待的结果。如果遇到问题，标记这一页。");
            int pages=decks.render("demo-deck",ppt);
            db.exec("INSERT INTO decks(id,section_id,name,pages) VALUES('demo-deck','python','递归与调用栈.pptx',?)",pages);
        }
        db.exec("INSERT INTO lessons(id,section_id,title,held_on,agenda,deck_id,state,page_no) VALUES('demo-live','python','递归与调用栈',?,'理解递归出口和调用栈，完成一题手动跟踪。','demo-deck','live',1)",today);
        db.exec("INSERT INTO lessons(id,section_id,title,held_on,agenda,deck_id,state) VALUES('demo-past','python','函数与参数',?,'复习函数调用与参数传递。','demo-deck','ended')",today.minusDays(7));
        db.exec("INSERT INTO lessons(id,section_id,title,held_on,agenda,deck_id) VALUES('demo-next','python','递归练习课',?,'复习递归出口，练习追踪调用顺序。','demo-deck')",today.plusDays(7));
        db.exec("INSERT INTO lesson_topics(id,lesson_id,title,page_no) VALUES('demo-topic','demo-past','函数返回值',2),('demo-recursion','demo-live','递归出口',2),('demo-stack','demo-live','调用栈',3)");
        db.exec("INSERT INTO topic_votes(topic_id,student_id,rating,note,pinned) VALUES('demo-recursion','p-student-2','practice','希望再看一个例子',FALSE),('demo-topic','p-student','unsure','需要复习函数返回顺序',TRUE)");
        db.exec("INSERT INTO cohorts(id,name,year_label) VALUES('demo-cohort','计算机 2601','2026级')");
        db.exec("INSERT INTO periods(id,name,starts,finishes) VALUES('demo-period','上午第二时段','09:50:00','11:25:00')");
        db.exec("INSERT INTO classrooms(id,name,location) VALUES('demo-room','教学楼 A · 302','教学楼 A 三层')");
        db.exec("INSERT INTO app_settings(name,setting_value) VALUES('current_term','demo-term')");
        db.exec("INSERT INTO feedback(lesson_id,page_no,student_id,x,y,note) VALUES('demo-live',2,'p-student-2',0.28,0.53,'为什么 n=0 时也返回 1？'),('demo-live',2,'p-student-3',0.36,0.56,'还想看一次出口的推导。'),('demo-past',2,'p-student',0.29,0.53,'复习返回值的变化。')");
        db.exec("INSERT INTO assignments(id,section_id,title,body,deadline,max_score) VALUES('demo-task','python','递归函数练习','实现一个递归阶乘函数，写出 n=4 时的调用和返回顺序。',?,100)", Db.now().plusDays(2).withHour(22).withMinute(0));
        db.exec("INSERT INTO submissions(assignment_id,student_id,body,state,submitted) VALUES('demo-task','p-student-2','4 → 3 → 2 → 1；1 → 2 → 6 → 24','submitted',?)",Db.now().minusHours(1));
        db.exec("INSERT INTO announcements(id,section_id,author_id,title,body) VALUES('demo-notice','python','demo-teacher','本周课程与练习','上课前请复习函数参数。课后练习将在周末截止。')");
        db.notifyUser("demo-student","课堂进行中 · 递归与调用栈","#class/demo-live");
        db.notifyUser("demo-student","新作业 · 递归函数练习","#assignment/demo-task");
        db.notifyUser("demo-teacher","周晴提交了递归函数练习","#assignment/demo-task");
        db.audit("demo-admin","完成演示名单导入","3 个教学班 · 3 名学生 · 1 名教师");
    }

    private void classRow(String id,String code,String title,String description,int weekday,String start,String end,String room) {
        db.exec("INSERT INTO courses(id,code,title,description) VALUES(?,?,?,?)","c-"+id,code,title,description);
        db.exec("INSERT INTO sections(id,course_id,term_id,code,teacher_id,cohort,weekday,starts,finishes,room) VALUES(?,?,'demo-term',?,'p-teacher','计算机 2601',?,?,?,?)",
            id,"c-"+id,code+"-01",weekday,java.time.LocalTime.parse(start),java.time.LocalTime.parse(end),room);
        db.exec("INSERT INTO enrollments(section_id,student_id) VALUES(?,'p-student')",id);
    }

    private static void slide(XMLSlideShow ppt,String title,String subtitle,String explanation,String code,String practice) {
        var slide=ppt.createSlide();
        slide.getBackground().setFillColor(new Color(247,248,241));
        var panel=slide.createAutoShape();
        panel.setShapeType(ShapeType.RECT);
        panel.setAnchor(new Rectangle2D.Double(72,350,1136,130));
        panel.setFillColor(new Color(13,51,55));
        panel.setLineColor(new Color(13,51,55));
        text(slide,"CAMPUSFLOW   /   计算机科学",72,56,1100,42,24,new Color(10,112,100));
        text(slide,title,72,125,1100,98,64,new Color(18,46,50));
        text(slide,subtitle,72,228,1100,48,29,new Color(9,104,89));
        text(slide,explanation,72,290,1100,50,25,new Color(38,67,69));
        text(slide,code,105,381,1050,85,42,Color.WHITE);
        text(slide,practice,72,535,1130,100,27,new Color(34,66,68));
    }

    private static void text(XSLFSlide slide,String value,double x,double y,double width,double height,double size,Color color) {
        var shape=slide.createTextBox();
        shape.setAnchor(new Rectangle2D.Double(x,y,width,height));
        var run=shape.addNewTextParagraph().addNewTextRun();
        run.setFontFamily("Microsoft YaHei");
        run.setFontSize(size);
        run.setFontColor(color);
        run.setText(value);
    }
}
