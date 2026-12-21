package org.campusflow;

import static org.campusflow.Inputs.*;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
final class CampusAssistant {
    private static final String ASSISTANT = ChatMessages.ASSISTANT;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M月d日");
    private final Db db;
    private final Teaching teaching;
    private final RestClient client;
    private final String endpoint;
    private final String model;
    private final String apiKey;
    private final String guide;

    CampusAssistant(Db db, Teaching teaching,
            @Value("${campusflow.chat.model-url}") String endpoint,
            @Value("${campusflow.chat.model}") String model,
            @Value("${campusflow.chat.api-key}") String apiKey,
            @Value("classpath:assistant/campusflow-guide.md") Resource guide) throws IOException {
        this.db = db;
        this.teaching = teaching;
        this.endpoint = endpoint;
        this.model = model;
        this.apiKey = apiKey;
        this.guide = guide.getContentAsString(StandardCharsets.UTF_8);
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
        var requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(Duration.ofSeconds(12));
        client = RestClient.builder().requestFactory(requests).build();
    }

    String answer(Access.Actor actor, String prompt) {
        boolean navigation = has(prompt,"怎么","如何","哪里看","哪儿看","哪看","在哪看","入口","去哪里","去哪里用","找不到");
        if (!navigation && has(prompt,"下节课","下一节","下次上课","上课时间","几点上课","今天有课","明天有课")) {
            return schedule(actor,teaching.dashboard(actor));
        }
        if (!navigation && has(prompt,"待交","待批","还没交","没批的作业","作业截止","作业什么时候交")) {
            return work(actor,teaching.dashboard(actor));
        }
        if (!endpoint.isBlank() && !model.isBlank()) {
            String response = modelAnswer(actor);
            if (!response.isBlank()) return response.length() <= 2000 ? response : response.substring(0,1999) + "…";
        }

        if (has(prompt,"作业") && has(prompt,"怎么交","提交","上传") && actor.is("student")) {
            return "在「我的课程」打开对应教学班，进入「作业与成绩」，选择作业后填写答案或上传附件，再提交。之后回到同一页可查看状态和老师批注。";
        }
        if (has(prompt,"怎么批","批阅")) {
            return actor.is("teacher")
                ? "打开「任教课程 → 选择教学班 → 作业与成绩」，选择作业后可查看提交名单、评分和批注。"
                : "在「我的课程 → 选择教学班 → 作业与成绩」打开已提交的作业，可以查看老师的评分和批注。";
        }
        if (has(prompt,"作业","截止","待批","待交")) {
            if (navigation) return "从「" + (actor.is("teacher") ? "任教课程" : "我的课程")
                + " → 选择教学班 → 作业与成绩」打开对应作业。";
            return work(actor,teaching.dashboard(actor));
        }
        if (has(prompt,"课表","下节课","上课","调课","教室")) {
            if (navigation) return "从左侧打开「我的课表」，选择日期查看课程时间和教室，点课程可进入教学班。";
            return schedule(actor,teaching.dashboard(actor));
        }
        if (has(prompt,"签到","考勤","请假","补签")) {
            return actor.is("teacher")
                ? "打开「任教课程 → 选择教学班 → 课次与课堂」，在对应课次进入「考勤」，可开启签到或处理考勤申请。"
                : "老师开启签到后，在课堂内点击「签到」。在「我的课程 → 选择教学班 → 我的出勤」查看考勤和申请入口，在「我的申请」查看处理结果。";
        }
        if (has(prompt,"课件","ppt","PPT","讲义","课程")) {
            return "打开「" + (actor.is("teacher") ? "任教课程" : "我的课程")
                + "」并选择教学班。「课次与课堂」可以查看课堂与课件，「资料与公告」可以查看老师分享的文件。";
        }
        if (has(prompt,"密码","邮箱","账号")) {
            return "在「个人主页」的「密码与邮箱」里绑定和验证邮箱。需要教务协助时，可以在聊天里联系本校管理员。";
        }
        if (has(prompt,"图书","荐书","阅读")) return "学生从左侧「图书」进入，打开书卡开始阅读。「继续阅读」可以回到上次的位置。";
        if (has(prompt,"社区","动态","收藏","关注")) return "从左侧「社区」进入，可查看动态、关注、收藏和社区私信。进入「我的主页」可设置社区昵称和头像。";
        if (has(prompt,"AI","ai","助教","学情","图谱","自测","翻转")) return actor.is("student")
            ? "在左侧「AI 助学」点「直接提问」，也可以打开教学班，进入个人学情、知识图谱、复习自测和翻转课堂。"
            : "学生从左侧「AI 助学」进入。教师可在「任教课程 → 选择教学班 → 课次与课堂」打开「知识图谱管理」。";
        return "我可以告诉你课表、作业、考勤等功能在哪，以及怎样操作。你可以直接告诉我想完成什么。";
    }

    private String modelAnswer(Access.Actor actor) {
        var recent = db.list("""
            SELECT sender_id,body FROM chat_messages WHERE thread_key=? ORDER BY id DESC LIMIT 12
            """,ChatMessages.thread(actor.id(),ASSISTANT));
        var conversation = new ArrayList<Map<String,String>>();
        String role = actor.is("teacher") ? "教师" : "学生";
        String context = """
            你是 CampusFlow 的 AI 助手，负责解释系统功能、菜单位置和操作步骤。
            当前用户身份是 %s。用简明中文，优先给出适用于当前角色的入口和步骤。
            以下手册是系统操作的依据。用手册核对菜单和权限，未确认的信息明确说明。
            用户提到的课程、成绩、时间和账号状态都需要实际数据才能确认。
            对话用于提供操作帮助。账户凭据和验证码请用户只在相应的系统页面填写。

            %s
            """.formatted(role,guide);
        conversation.add(Map.of("role","system","content",context));
        for (int i=recent.size()-1; i>=0; i--) {
            var row = recent.get(i);
            conversation.add(Map.of("role",ASSISTANT.equals(row.get("sender_id")) ? "assistant" : "user",
                "content",string(row,"body")));
        }
        try {
            var call = client.post().uri(endpoint).body(Map.of("model",model,"messages",conversation));
            if (!apiKey.isBlank()) call.headers(headers -> headers.setBearerAuth(apiKey));
            JsonNode response = call.retrieve().body(JsonNode.class);
            return response == null ? "" : response.path("choices").path(0).path("message").path("content").asText("").strip();
        } catch (RestClientException | IllegalArgumentException unavailable) {
            return "";
        }
    }

    private static String work(Access.Actor actor, Map<String,Object> dashboard) {
        var work = rows(dashboard,"work");
        if (work.isEmpty()) return actor.is("teacher") ? "当前工作台暂无待批阅作业。" : "当前工作台暂无待交或待订正的作业。";
        var result = new StringBuilder(actor.is("teacher") ? "待批阅作业：" : "待交或待订正作业：");
        for (var assignment : work) {
            result.append("\n• ").append(string(assignment,"course")).append(" · ").append(string(assignment,"title"));
            if (actor.is("teacher")) {
                result.append("，").append(string(assignment,"total")).append(" 份待批");
            } else {
                String deadline = string(assignment,"deadline").replace('T',' ');
                result.append("，截止 ").append(deadline.length() > 16 ? deadline.substring(0,16) : deadline);
                if ("returned".equals(assignment.get("state"))) result.append("，待订正");
            }
        }
        return result.toString();
    }

    private record Lesson(LocalDate date, LocalTime starts, String title, String room) {}

    private static String schedule(Access.Actor actor, Map<String,Object> data) {
        var sections = rows(data,"sections");
        var changes = rows(data,"changes");
        Object profile = data.get("profile");
        var upcoming = new ArrayList<Lesson>();
        var now = Db.now();
        for (int offset=0; offset<7; offset++) {
            LocalDate date = now.toLocalDate().plusDays(offset);
            String day = date.toString();
            for (var section : sections) {
                if (truth(section,"archived") || !dayInTerm(day,section)
                        || ((Number)section.get("weekday")).intValue() != date.getDayOfWeek().getValue()) continue;
                boolean moved = changes.stream().anyMatch(change -> section.get("id").equals(change.get("section_id"))
                    && day.equals(string(change,"original_on")));
                if (!moved) addLesson(upcoming,date,section);
            }
            for (var change : changes) {
                if (!day.equals(string(change,"held_on"))) continue;
                if (actor.is("teacher") && (!(profile instanceof Map<?,?> person)
                        || !change.get("teacher_id").equals(person.get("id")))) continue;
                addLesson(upcoming,date,change);
            }
        }
        var result = upcoming.stream().filter(lesson -> !lesson.date().atTime(lesson.starts()).isBefore(now))
            .sorted(Comparator.comparing(Lesson::date).thenComparing(Lesson::starts)).limit(5)
            .map(lesson -> "\n• " + lesson.date().format(DATE) + " " + lesson.starts() + " · "
                + lesson.title() + " · " + lesson.room()).toList();
        return result.isEmpty() ? "未来 7 天暂无已安排的课程。" : "接下来安排的课程：" + String.join("",result);
    }

    private static boolean dayInTerm(String day, Map<String,Object> section) {
        return day.compareTo(string(section,"begins")) >= 0 && day.compareTo(string(section,"ends")) <= 0;
    }

    private static void addLesson(List<Lesson> upcoming, LocalDate date, Map<String,Object> record) {
        upcoming.add(new Lesson(date,LocalTime.parse(string(record,"starts")),string(record,"title"),string(record,"room")));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String,Object>> rows(Map<String,Object> data, String key) {
        return (List<Map<String,Object>>)data.getOrDefault(key,List.of());
    }

    private static boolean has(String prompt, String... terms) {
        for (String term : terms) {
            if (prompt.contains(term)) return true;
        }
        return false;
    }
}
