package org.campusflow;

import static org.campusflow.Inputs.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Course-level knowledge points derived from the existing lesson knowledge points. */
@Component
final class AiKnowledge {
    private final Db db;

    AiKnowledge(Db db) { this.db=db; }

    record Location(String topicId,String lessonId,String chapter,int page,boolean hasDeck) {}
    record Node(String id,String title,List<Location> locations) {
        String representative() { return locations.get(0).topicId(); }
    }
    record Edge(String from,String to,String relation,boolean teacherDefined) {}

    static String normalized(String title) {
        return title.strip().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);
    }

    List<Node> nodes(String section,boolean includePlanned) {
        var data=db.list("""
            SELECT t.id,t.title,t.page_no,l.id AS lesson_id,l.title AS chapter,l.deck_id,l.state
            FROM lesson_topics t JOIN lessons l ON l.id=t.lesson_id
            WHERE l.section_id=? AND (?=TRUE OR l.state<>'planned')
            ORDER BY l.held_on,t.page_no,t.title,t.id
            """,section,includePlanned);
        var nodes=new LinkedHashMap<String,Node>();
        for (var row:data) {
            String title=string(row,"title");
            String key=UUID.nameUUIDFromBytes((section+"\n"+normalized(title)).getBytes(StandardCharsets.UTF_8)).toString();
            var node=nodes.computeIfAbsent(key,id->new Node(id,title,new ArrayList<>()));
            node.locations().add(new Location(string(row,"id"),string(row,"lesson_id"),string(row,"chapter"),
                ((Number)row.get("page_no")).intValue(),row.get("deck_id")!=null && !"planned".equals(row.get("state"))));
        }
        return new ArrayList<>(nodes.values());
    }

    Node node(List<Node> nodes,String id) {
        return nodes.stream().filter(n->n.id().equals(id)).findFirst().orElseThrow(Inputs::missing);
    }

    Map<String,Node> byTopic(List<Node> nodes) {
        var result=new LinkedHashMap<String,Node>();
        for (var node:nodes) for (var location:node.locations()) result.put(location.topicId(),node);
        return result;
    }

    List<Edge> edges(String section,List<Node> nodes) {
        var valid=new HashSet<String>();
        var byLesson=new LinkedHashMap<String,List<String>>();
        for (var node:nodes) {
            valid.add(node.id());
            for (var location:node.locations()) {
                var list=byLesson.computeIfAbsent(location.lessonId(),key->new ArrayList<>());
                if (!list.contains(node.id())) list.add(node.id());
            }
        }
        var result=new LinkedHashMap<String,Edge>();
        for (var list:byLesson.values()) for (int i=0;i<list.size();i++) for(int j=i+1;j<list.size();j++) {
            var edge=canonical(list.get(i),list.get(j),"related",false);
            result.put(key(edge),edge);
        }
        for (var row:db.list("SELECT * FROM ai_knowledge_edges WHERE section_id=?",section)) {
            String from=string(row,"from_node"),to=string(row,"to_node");
            if (valid.contains(from)&&valid.contains(to)) {
                var edge=canonical(from,to,string(row,"relation"),true);
                result.put(key(edge),edge);
            }
        }
        return new ArrayList<>(result.values());
    }

    static Edge canonical(String from,String to,String relation,boolean teacherDefined) {
        if ("related".equals(relation)&&from.compareTo(to)>0) return new Edge(to,from,relation,teacherDefined);
        return new Edge(from,to,relation,teacherDefined);
    }

    private static String key(Edge edge) { return edge.from()+"|"+edge.to()+"|"+edge.relation(); }

    static boolean reachable(List<Edge> edges,String from,String target,Set<String> visited) {
        if(from.equals(target)) return true;
        if(!visited.add(from)) return false;
        for(var edge:edges) if ("prerequisite".equals(edge.relation())&&edge.from().equals(from)
            &&reachable(edges,edge.to(),target,visited)) return true;
        return false;
    }

    List<Map<String,Object>> resources(String section,Node node) {
        var resources=db.list("""
            SELECT r.title,r.chapter,r.media_id,r.link,m.filename FROM resources r
            LEFT JOIN media m ON m.id=r.media_id WHERE r.section_id=? ORDER BY r.chapter,r.title
            """,section);
        return resources.stream().filter(row -> {
            String chapter=normalized(string(row,"chapter"));
            String title=normalized(string(row,"title"));
            String topic=normalized(node.title());
            return chapter.equals(topic)||chapter.contains(topic)||title.contains(topic)||
                node.locations().stream().anyMatch(l->normalized(l.chapter()).equals(chapter));
        }).toList();
    }
}
