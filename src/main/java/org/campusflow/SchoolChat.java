package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/chat")
class SchoolChat {
    private static final String DIRECTORY = """
        SELECT u.id,u.role,COALESCE(p.name,u.name) AS name,p.code,p.cohort,p.program,c.year_label AS grade
        FROM users u LEFT JOIN people p ON p.email=u.email AND p.kind=u.role AND p.archived=FALSE
        LEFT JOIN cohorts c ON c.name=p.cohort
        WHERE u.active=TRUE AND (u.role='admin' OR p.id IS NOT NULL)
        """;
    private static final String STAFF = " AND u.role IN ('teacher','student')";
    private final Db db;
    private final Access access;
    private final ChatMessages messages;
    private final CampusAssistant assistant;

    SchoolChat(Db db, Access access, ChatMessages messages, CampusAssistant assistant) {
        this.db = db;
        this.access = access;
        this.messages = messages;
        this.assistant = assistant;
    }

    static Map<String,Object> schoolAdministrator(Db db) {
        return db.one("""
            SELECT id,name,role FROM users WHERE role='admin' AND active=TRUE ORDER BY created,id LIMIT 1
            """);
    }

    @GetMapping
    Map<String,Object> inbox(HttpServletRequest request) {
        var actor = access.actor(request);
        var pinned = new ArrayList<Map<String,Object>>();
        if (actor.is("admin")) {
            pinned.add(Map.of("id",ChatMessages.PLATFORM,"name","总管理员","role","platform","group","fixed"));
        } else {
            var schoolAdmin = schoolAdministrator(db);
            if (schoolAdmin != null) {
                String id = string(schoolAdmin,"id");
                pinned.add(Map.of("id",id,"name","学校管理员","role","admin","group","fixed"));
            }
            pinned.add(Map.of("id",ChatMessages.ASSISTANT,"name","AI 助手","role","assistant","group","fixed"));
        }

        var contacts = new LinkedHashMap<String,Map<String,Object>>();
        var requests = new ArrayList<Map<String,Object>>();
        var links = db.list("""
            SELECT state,requested_by,created,CASE WHEN user_a=? THEN user_b ELSE user_a END AS peer
            FROM chat_friendships WHERE user_a=? OR user_b=? ORDER BY created DESC
            """,actor.id(),actor.id(),actor.id());
        for (var relation : links) {
            String peer = string(relation,"peer");
            var account = find(peer);
            if (account == null) continue;
            if ("accepted".equals(relation.get("state"))) {
                if (pinned.stream().noneMatch(item -> peer.equals(item.get("id")))) {
                    contacts.put(peer,contact(account,"friends"));
                }
            } else {
                var entry = profile(account);
                entry.put("direction",actor.id().equals(relation.get("requested_by")) ? "outgoing" : "incoming");
                entry.put("created",string(relation,"created"));
                requests.add(entry);
            }
        }
        if (actor.is("admin")) {
            var existing = db.list("""
                SELECT DISTINCT CASE WHEN sender_id=? THEN recipient_id ELSE sender_id END AS peer FROM chat_messages
                WHERE sender_id=? OR recipient_id=?
                """,actor.id(),actor.id(),actor.id());
            for (var item : existing) {
                String peer = string(item,"peer");
                if (contacts.containsKey(peer) || ChatMessages.PLATFORM.equals(peer)) continue;
                var account = find(peer);
                if (account != null) contacts.put(peer,contact(account,"conversations"));
            }
            for (var account : db.list(DIRECTORY + STAFF + " ORDER BY u.created DESC,u.id LIMIT 50")) {
                contacts.putIfAbsent(string(account,"id"),contact(account,"conversations"));
            }
        }
        var list = new ArrayList<>(pinned);
        list.addAll(contacts.values());
        var enriched = messages.summaries(list,actor.id()).stream().sorted((a,b) ->
            string(b,"updated").compareTo(string(a,"updated"))).toList();
        return Map.of("contacts",enriched,"requests",requests);
    }

    @GetMapping("/directory")
    List<Map<String,Object>> search(HttpServletRequest request, @RequestParam(defaultValue="") String q) {
        var actor = access.actor(request);
        String query = text(Map.of("q",q),"q",80);
        if (query.isBlank()) return List.of();
        String pattern = "%" + query.replace("!","!!").replace("%","!%").replace("_","!_") + "%";
        return db.list(DIRECTORY + STAFF + """
            AND u.id<>?
            AND (LOWER(p.name) LIKE LOWER(?) ESCAPE '!' OR LOWER(p.code) LIKE LOWER(?) ESCAPE '!')
            ORDER BY p.name,p.code LIMIT 25
            """,actor.id(),pattern,pattern).stream().<Map<String,Object>>map(account -> {
                var result = profile(account);
                result.put("relationship",actor.is("admin") ? "accepted" : relationship(actor.id(),string(account,"id")));
                return result;
            }).toList();
    }

    @PostMapping("/requests/{peer}")
    Map<String,Object> requestFriend(HttpServletRequest request, @PathVariable String peer,
            @RequestBody Map<String,Object> input) {
        var actor = access.actor(request);
        String action = option(input,"action","request","accept","decline","cancel");
        var person = exists(find(peer));
        if (actor.id().equals(peer) || ("request".equals(action) && "admin".equals(person.get("role")))) throw forbidden();
        if (actor.is("admin") && "request".equals(action)) return Map.of("relationship","accepted");
        String a = actor.id().compareTo(peer) < 0 ? actor.id() : peer;
        String b = a.equals(peer) ? actor.id() : peer;
        switch (action) {
            case "request" -> db.exec("""
                INSERT INTO chat_friendships(user_a,user_b,requested_by) VALUES(?,?,?)
                ON DUPLICATE KEY UPDATE user_a=user_a
                """,a,b,actor.id());
            case "accept" -> {
                if (db.exec("""
                    UPDATE chat_friendships SET state='accepted' WHERE user_a=? AND user_b=?
                    AND requested_by=? AND state='pending'
                    """,a,b,peer) == 0) throw bad("申请已处理或已撤回");
            }
            case "decline","cancel" -> {
                String sender = "cancel".equals(action) ? actor.id() : peer;
                if (db.exec("""
                    DELETE FROM chat_friendships WHERE user_a=? AND user_b=? AND requested_by=? AND state='pending'
                    """,a,b,sender) == 0) throw bad("申请已处理或已撤回");
            }
            default -> throw bad("好友操作无效");
        }
        return Map.of("relationship",relationship(actor.id(),peer));
    }

    @GetMapping("/messages/{peer}")
    Map<String,Object> page(HttpServletRequest request,@PathVariable String peer,
            @RequestParam(defaultValue="0") long before,@RequestParam(defaultValue="0") long after) {
        var actor = access.actor(request);
        allow(actor,peer);
        return messages.page(actor.id(),peer,before,after);
    }

    @PostMapping("/messages/{peer}")
    Map<String,Object> send(HttpServletRequest request,@PathVariable String peer,
            @RequestBody Map<String,Object> input) {
        var actor = access.actor(request);
        allow(actor,peer);
        String nonce = ChatMessages.nonce(input);
        String body = messages.send(actor.id(),peer,nonce,ChatMessages.body(input));
        if (ChatMessages.ASSISTANT.equals(peer) && messages.find(peer,actor.id(),nonce) == null) {
            messages.send(peer,actor.id(),nonce,assistant.answer(actor,body));
        }
        return Map.of("ok",true);
    }

    @PostMapping("/messages/{peer}/read")
    Map<String,Object> read(HttpServletRequest request,@PathVariable String peer,
            @RequestBody Map<String,Object> input) {
        var actor = access.actor(request);
        allow(actor,peer);
        return messages.read(actor.id(),peer,readPosition(input));
    }

    static long readPosition(Map<String,Object> input) {
        try {
            return Long.parseLong(required(input,"through",19));
        } catch (NumberFormatException invalid) {
            throw bad("消息位置无效");
        }
    }

    private void allow(Access.Actor actor, String peer) {
        if (actor.id().equals(peer)) throw forbidden();
        if (ChatMessages.ASSISTANT.equals(peer) && !actor.is("admin")) return;
        if (ChatMessages.PLATFORM.equals(peer) && actor.is("admin")) return;
        var other = find(peer);
        if (other == null) throw forbidden();
        if (!actor.is("admin") && "admin".equals(other.get("role"))) {
            var fixed = schoolAdministrator(db);
            if (fixed != null && peer.equals(fixed.get("id"))) return;
        }
        if (actor.is("admin") && !"admin".equals(other.get("role"))) return;
        if (!"accepted".equals(relationship(actor.id(),peer))) throw forbidden();
    }

    private Map<String,Object> find(String id) {
        return db.one(DIRECTORY + " AND u.id=?",id);
    }

    private String relationship(String first, String second) {
        String a = first.compareTo(second) < 0 ? first : second;
        String b = a.equals(first) ? second : first;
        var row = db.one("SELECT state,requested_by FROM chat_friendships WHERE user_a=? AND user_b=?",a,b);
        if (row == null) return "none";
        if ("accepted".equals(row.get("state"))) return "accepted";
        return first.equals(row.get("requested_by")) ? "outgoing" : "incoming";
    }

    private static Map<String,Object> contact(Map<String,Object> person, String group) {
        var data = profile(person);
        data.put("group",group);
        return data;
    }

    private static LinkedHashMap<String,Object> profile(Map<String,Object> person) {
        var data = new LinkedHashMap<String,Object>();
        for (String key : List.of("id","name","role","code","cohort","program","grade")) {
            data.put(key,string(person,key));
        }
        return data;
    }
}
