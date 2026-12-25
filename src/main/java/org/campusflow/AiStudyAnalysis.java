package org.campusflow;

import static org.campusflow.Inputs.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Explainable mastery uses graded answers; questions and feedback remain learning clues. */
@Component
final class AiStudyAnalysis {
    private final Db db;
    private final AiKnowledge knowledge;
    private final ObjectMapper json;

    AiStudyAnalysis(Db db,AiKnowledge knowledge,ObjectMapper json) {
        this.db=db;this.knowledge=knowledge;this.json=json;
    }

    record Evidence(String kind,String id,String question,String selected,String expected,boolean correct,String rationale,String created) {}
    record Clue(String kind,String text,String created) {}
    record Report(AiKnowledge.Node node,String status,int recentAnswers,int recentWrong,int totalAnswers,
                  List<Evidence> evidence,List<Clue> clues,String recommendation,int priority) {}

    List<Report> reports(String section,Access.Actor student,String person,List<AiKnowledge.Node> nodes) {
        var byTopic=knowledge.byTopic(nodes);
        var evidence=new LinkedHashMap<String,List<Evidence>>();
        var clues=new LinkedHashMap<String,List<Clue>>();
        for(var row:db.list("""
            SELECT q.id,q.topic_id,q.kind,q.question,q.options_json,q.correct_index,q.rationale,
                a.selected_index,a.correct,a.created
            FROM ai_quiz_attempts a JOIN ai_quizzes q ON q.id=a.quiz_id
            WHERE q.section_id=? AND a.student_id=?
            """,section,person)) {
            var node=byTopic.get(string(row,"topic_id"));
            if(node==null) continue;
            var options=AiPractice.decode(json,string(row,"options_json"));
            add(evidence,node,new Evidence(string(row,"kind"),string(row,"id"),string(row,"question"),
                optionAt(options,row,"selected_index"),optionAt(options,row,"correct_index"),
                truth(row,"correct"),string(row,"rationale"),string(row,"created")));
        }
        addTeachingQuizEvidence(section,person,nodes,evidence,clues);
        for(var row:db.list("""
            SELECT id,topic_id,variant_question,variant_options,selected_index,correct_index,correct,rationale,updated
            FROM ai_flip_sessions WHERE section_id=? AND student_id=? AND state='completed'
            """,section,person)) {
            var node=byTopic.get(string(row,"topic_id"));
            if(node==null) continue;
            var options=AiPractice.decode(json,string(row,"variant_options"));
            add(evidence,node,new Evidence("flip",string(row,"id"),string(row,"variant_question"),
                optionAt(options,row,"selected_index"),optionAt(options,row,"correct_index"),
                truth(row,"correct"),string(row,"rationale"),string(row,"updated")));
        }
        for(var row:db.list("""
            SELECT v.topic_id,v.rating,v.note,v.updated FROM topic_votes v JOIN lesson_topics t ON t.id=v.topic_id
            JOIN lessons l ON l.id=t.lesson_id WHERE l.section_id=? AND v.student_id=?
            """,section,person)) {
            var node=byTopic.get(string(row,"topic_id"));
            if(node!=null&&(!"got_it".equals(row.get("rating"))||!string(row,"note").isBlank()))
                add(clues,node,new Clue("feedback","知识点反馈："+rating(string(row,"rating"))+
                    (string(row,"note").isBlank()?"":" · "+string(row,"note")),string(row,"updated")));
        }
        for(var row:db.list("""
            SELECT f.lesson_id,f.page_no,f.note,f.created FROM feedback f JOIN lessons l ON l.id=f.lesson_id
            WHERE l.section_id=? AND f.student_id=?
            """,section,person)) {
            for(var node:nodes) if(node.locations().stream().anyMatch(l->l.lessonId().equals(row.get("lesson_id"))
                &&l.page()>0&&l.page()==((Number)row.get("page_no")).intValue()))
                add(clues,node,new Clue("feedback","课堂第 "+row.get("page_no")+" 页反馈："+string(row,"note"),string(row,"created")));
        }
        for(var row:db.list("""
            SELECT q.body,q.answer,q.created,ql.lesson_id FROM questions q
            LEFT JOIN question_lessons ql ON ql.question_id=q.id WHERE q.section_id=? AND q.user_id=?
            """,section,student.id())) {
            String body=string(row,"body");
            for(var node:match(nodes,body,string(row,"lesson_id")))
                add(clues,node,new Clue("class_question",body+
                    (string(row,"answer").isBlank()?"":"\n教师回复："+string(row,"answer")),string(row,"created")));
        }
        for(var row:db.list("""
            SELECT t.question,t.created,ct.topic_id FROM ai_chat_turns t JOIN ai_conversations c ON c.id=t.conversation_id
            LEFT JOIN ai_chat_topics ct ON ct.conversation_id=c.id WHERE c.section_id=? AND c.student_id=?
            """,section,person)) {
            var explicit=byTopic.get(string(row,"topic_id"));
            var recognized=match(nodes,string(row,"question"),"");
            var matches=!recognized.isEmpty()?recognized:explicit!=null?List.of(explicit):List.<AiKnowledge.Node>of();
            for(var node:matches) add(clues,node,new Clue("ai_question",string(row,"question"),string(row,"created")));
        }
        var reports=new ArrayList<Report>();
        for(var node:nodes) {
            var total=evidence.getOrDefault(node.id(),List.of()).stream()
                .sorted(Comparator.comparing(Evidence::created).reversed().thenComparing(Evidence::id)).toList();
            var recent=total.stream().limit(5).toList();
            int wrong=(int)recent.stream().filter(e->!e.correct()).count();
            var signals=clues.getOrDefault(node.id(),List.of()).stream()
                .sorted(Comparator.comparing(Clue::created).reversed()).limit(12).toList();
            String status=wrong>=2?"review":recent.size()>=3&&wrong*5<=recent.size()?"mastered":"insufficient";
            String recommendation=switch(status) {
                case "review" -> "最近 "+recent.size()+" 次实际作答中有 "+wrong+" 次错误。回看相关资料、订正错题后做针对性自测。";
                case "mastered" -> "近期 "+recent.size()+" 次实际作答表现较稳定，可继续练习巩固。";
                default -> "有效作答证据暂不足"+(signals.isEmpty()?"":"，已有提问或反馈线索")+"。可完成一次诊断练习。";
            };
            int priority="review".equals(status)?1:"insufficient".equals(status)&&!signals.isEmpty()?2:
                "insufficient".equals(status)?3:4;
            reports.add(new Report(node,status,recent.size(),wrong,total.size(),recent,signals,recommendation,priority));
        }
        return reports;
    }

    private static String optionAt(List<String> options,Map<String,Object> row,String key) {
        int index=((Number)row.get(key)).intValue();
        return index>=0&&index<options.size()?options.get(index):"";
    }

    /** Teaching-live has its own quiz tables; use them when that module is included in the school schema. */
    private void addTeachingQuizEvidence(String section,String person,List<AiKnowledge.Node> nodes,
                                         Map<String,List<Evidence>> evidence,Map<String,List<Clue>> clues) {
        if(!SchoolSql.declaresTable("lesson_quizzes")||!SchoolSql.declaresTable("lesson_quiz_answers"))return;
        for(var row:db.list("""
            SELECT q.id,q.lesson_id,q.question,q.option_a,q.option_b,q.option_c,q.option_d,q.correct_option,q.explanation,
                a.selected_option,a.is_correct,a.submitted_at
            FROM lesson_quiz_answers a JOIN lesson_quizzes q ON q.id=a.quiz_id
            JOIN lessons l ON l.id=q.lesson_id
            WHERE l.section_id=? AND a.student_id=? AND q.state='closed'
            """,section,person)) {
            String question=string(row,"question"),created=string(row,"submitted_at");
            var matches=match(nodes,question,string(row,"lesson_id"));
            // A teaching quiz may not specify a knowledge point. Do not assign a grade to ambiguous topics.
            if(matches.size()!=1) {
                for(var node:matches)add(clues,node,new Clue("feedback","已完成随堂测验："+question,created));
                continue;
            }
            var options=List.of(string(row,"option_a"),string(row,"option_b"),string(row,"option_c"),string(row,"option_d"));
            int selected=((Number)row.get("selected_option")).intValue()-1;
            int correct=((Number)row.get("correct_option")).intValue()-1;
            if(selected<0||selected>=options.size()||correct<0||correct>=options.size())continue;
            add(evidence,matches.get(0),new Evidence("classroom",string(row,"id"),question,options.get(selected),options.get(correct),
                truth(row,"is_correct"),string(row,"explanation"),created));
        }
    }

    private static <T> void add(Map<String,List<T>> map,AiKnowledge.Node node,T item) {
        map.computeIfAbsent(node.id(),key->new ArrayList<>()).add(item);
    }

    private static String rating(String value) {
        return switch(value) {case "got_it"->"已掌握";case "unsure"->"还不熟";default->"想再练习";};
    }

    private static List<AiKnowledge.Node> match(List<AiKnowledge.Node> nodes,String body,String lesson) {
        String lower=AiKnowledge.normalized(body);
        var scope=lesson.isBlank()?nodes:nodes.stream()
            .filter(n->n.locations().stream().anyMatch(l->l.lessonId().equals(lesson))).toList();
        var exact=scope.stream().filter(n->lower.contains(AiKnowledge.normalized(n.title()))).toList();
        if(!exact.isEmpty()) return exact;
        var terms=AiMaterialSearch.terms(body);
        AiKnowledge.Node best=null;double bestScore=0,second=0;
        for(var node:scope) {
            var titleTerms=AiMaterialSearch.terms(node.title());
            long overlap=titleTerms.stream().filter(terms::contains).count();
            double score=titleTerms.isEmpty()?0:(double)overlap/titleTerms.size();
            if(overlap<2)continue;
            if(score>bestScore){second=bestScore;bestScore=score;best=node;}
            else second=Math.max(second,score);
        }
        if(best!=null&&bestScore>=0.6&&bestScore-second>=0.2)return List.of(best);
        return !lesson.isBlank()&&scope.size()==1?scope:List.of();
    }
}
