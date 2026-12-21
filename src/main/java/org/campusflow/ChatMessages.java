package org.campusflow;

import static org.campusflow.Inputs.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
final class ChatMessages {
    static final String PLATFORM = "platform";
    static final String ASSISTANT = "assistant";
    private static final int PAGE_SIZE = 60;
    private final Db db;

    ChatMessages(Db db) { this.db = db; }

    static String thread(String first, String second) {
        return first.compareTo(second) < 0 ? first + ":" + second : second + ":" + first;
    }

    static String body(Map<String,Object> input) {
        String message = text(input,"body",2000);
        if (message.isBlank()) throw bad("请输入消息");
        return message;
    }

    static String nonce(Map<String,Object> input) {
        String value = required(input,"nonce",36);
        if (!value.matches("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")) {
            throw bad("消息标识无效，请重新发送");
        }
        return value;
    }

    Map<String,Object> summary(Map<String,Object> contact, String viewer, String peer) {
        String key = thread(viewer,peer);
        var latest = db.one("""
            SELECT body,created FROM chat_messages WHERE thread_key=? ORDER BY id DESC LIMIT 1
            """,key);
        int unread = db.count("""
            SELECT COUNT(*) FROM chat_messages m
            LEFT JOIN chat_read_positions r ON r.thread_key=m.thread_key AND r.viewer_id=?
            WHERE m.thread_key=? AND m.sender_id<>? AND m.id>COALESCE(r.last_read,0)
            """,viewer,key,viewer);
        var result = new LinkedHashMap<>(contact);
        result.put("preview",latest == null ? "" : string(latest,"body"));
        result.put("updated",latest == null ? "" : string(latest,"created"));
        result.put("unread",unread);
        return result;
    }


    List<Map<String,Object>> summaries(List<Map<String,Object>> contacts, String viewer) {
        if (contacts.isEmpty()) return List.of();
        var keys = contacts.stream().map(contact -> thread(viewer,string(contact,"id"))).toList();
        var parameters = new ArrayList<>(List.of(viewer,viewer));
        parameters.addAll(keys);
        String placeholders = String.join(",",Collections.nCopies(keys.size(),"?"));
        var summaries = db.list("""
            SELECT stats.thread_key,stats.unread,last_message.body,last_message.created
            FROM (
                SELECT m.thread_key,MAX(m.id) AS latest,
                    SUM(CASE WHEN m.sender_id<>? AND m.id>COALESCE(r.last_read,0) THEN 1 ELSE 0 END) AS unread
                FROM chat_messages m LEFT JOIN chat_read_positions r ON r.thread_key=m.thread_key AND r.viewer_id=?
                WHERE m.thread_key IN (%s) GROUP BY m.thread_key
            ) stats JOIN chat_messages last_message ON last_message.id=stats.latest
            """.formatted(placeholders),parameters.toArray());
        var byThread = new HashMap<String,Map<String,Object>>();
        summaries.forEach(row -> byThread.put(string(row,"thread_key"),row));
        return contacts.stream().<Map<String,Object>>map(contact -> {
            var data = new LinkedHashMap<>(contact);
            var summary = byThread.getOrDefault(thread(viewer,string(contact,"id")),Map.of());
            data.put("preview",string(summary,"body"));
            data.put("updated",string(summary,"created"));
            data.put("unread",summary.getOrDefault("unread",0));
            return data;
        }).toList();
    }

    Map<String,Object> page(String viewer, String peer, long before, long after) {
        if (before < 0 || after < 0 || (before > 0 && after > 0)) throw bad("消息分页参数无效");
        String key = thread(viewer,peer);
        List<Map<String,Object>> rows;
        if (after > 0) {
            rows = db.list("""
                SELECT id,sender_id,body,created FROM chat_messages WHERE thread_key=? AND id>?
                ORDER BY id ASC LIMIT ?
                """,key,after,PAGE_SIZE+1);
        } else if (before > 0) {
            rows = db.list("""
                SELECT id,sender_id,body,created FROM chat_messages WHERE thread_key=? AND id<?
                ORDER BY id DESC LIMIT ?
                """,key,before,PAGE_SIZE+1);
        } else {
            rows = db.list("""
                SELECT id,sender_id,body,created FROM chat_messages WHERE thread_key=?
                ORDER BY id DESC LIMIT ?
                """,key,PAGE_SIZE+1);
        }
        boolean more = rows.size() > PAGE_SIZE;
        var items = new ArrayList<>(rows.stream().limit(PAGE_SIZE).map(row -> message(row,viewer)).toList());
        if (after == 0) Collections.reverse(items);
        return Map.of("messages",items,"more",more);
    }

    private static Map<String,Object> message(Map<String,Object> row, String viewer) {
        return Map.of("id",row.get("id"),"body",string(row,"body"),"created",string(row,"created"),
            "mine",viewer.equals(row.get("sender_id")));
    }

    String send(String sender, String recipient, String nonce, String message) {
        String key = thread(sender,recipient);
        db.exec("""
            INSERT INTO chat_messages(thread_key,sender_id,recipient_id,nonce,body) VALUES(?,?,?,?,?)
            ON DUPLICATE KEY UPDATE id=id
            """,key,sender,recipient,nonce,message);
        return string(find(sender,recipient,nonce),"body");
    }

    Map<String,Object> find(String sender, String recipient, String nonce) {
        return db.one("SELECT body,id FROM chat_messages WHERE thread_key=? AND sender_id=? AND nonce=?",
            thread(sender,recipient),sender,nonce);
    }

    Map<String,Object> read(String viewer, String peer, long through) {
        String key = thread(viewer,peer);
        if (through < 1 || db.one("SELECT id FROM chat_messages WHERE thread_key=? AND id=?",key,through) == null) {
            throw bad("消息已更新，请重新打开会话");
        }
        db.exec("""
            INSERT INTO chat_read_positions(viewer_id,thread_key,last_read) VALUES(?,?,?)
            ON DUPLICATE KEY UPDATE last_read=GREATEST(last_read,VALUES(last_read))
            """,viewer,key,through);
        return Map.of("ok",true);
    }
}
