package org.campusflow;

import static org.campusflow.Inputs.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class Usernames {
    private static final int MAX_LEGACY_LENGTH = 80;
    private final Db db;

    Usernames(Db db) { this.db = db; }

    Map<String, Object> account(String role, String username) {
        return db.one("""
            SELECT u.id,u.password,u.active FROM school_logins n
            JOIN users u ON u.id=n.user_id WHERE n.login_role=? AND n.username_key=?
            AND (u.role=n.login_role OR (u.role='admin' AND n.login_role='teacher'))
            """, role, key(username));
    }

    String ofUser(String id) {
        var row = db.one("SELECT username FROM school_logins WHERE user_id=?", id);
        return row == null ? "" : string(row, "username");
    }

    Map<String, String> ofEmail(String email) {
        var row = db.one("""
            SELECT n.username,n.login_role FROM school_logins n
            JOIN users u ON u.id=n.user_id WHERE u.email=?
            """, email);
        return row == null ? Map.of("username","","role","") :
            Map.of("username", string(row,"username"), "role", string(row,"login_role"));
    }

    void assign(String userId, String role, String username) {
        try { insert(userId, role, username); }
        catch (DuplicateKeyException e) { throw bad("该用户名已被使用，请换一个"); }
    }

    void rename(String userId, String username) {
        try {
            db.exec("UPDATE school_logins SET username=?,username_key=? WHERE user_id=?",
                username, key(username), userId);
        } catch (DuplicateKeyException e) {
            throw bad("该用户名已被使用，请换一个");
        }
    }

    void changeRole(String userId, String role) {
        try { db.exec("UPDATE school_logins SET login_role=? WHERE user_id=?", role, userId); }
        catch (DuplicateKeyException e) { throw bad("新身份下已有同名账号，请先修改姓名"); }
    }

    @Transactional
    public void backfill() {
        var pending = db.list("""
            SELECT u.id,u.role,CASE WHEN u.role='admin' THEN 'admin' ELSE COALESCE(a.username,u.name) END AS name
            FROM users u LEFT JOIN school_logins n ON n.user_id=u.id LEFT JOIN account_usernames a ON a.user_id=u.id
            WHERE n.user_id IS NULL ORDER BY CASE WHEN u.role='admin' THEN 0 ELSE 1 END,u.created,u.id
            """);
        var duplicates = new ArrayList<Map<String, Object>>();
        // Reserve each existing name before assigning suffixes to shared names.
        for (var user : pending) {
            String id = string(user, "id"), original = originalName(user);
            try { insert(id, loginRole(user), original); }
            catch (DuplicateKeyException e) {
                if (ofUser(id).isEmpty()) duplicates.add(user);
            }
        }
        for (var user : duplicates) {
            String id = string(user, "id"), original = originalName(user);
            int number = 2;
            while (ofUser(id).isEmpty()) {
                String suffix = "_" + number++;
                int end = Math.min(original.length(), MAX_LEGACY_LENGTH - suffix.length());
                if (end > 0 && Character.isHighSurrogate(original.charAt(end - 1))) end--;
                try { insert(id, loginRole(user), original.substring(0, end) + suffix); }
                catch (DuplicateKeyException ignored) { }
            }
        }
    }

    private static String originalName(Map<String, Object> user) {
        String name = string(user, "name").strip();
        if (name.equalsIgnoreCase("admin") && !"admin".equals(user.get("role"))) return name + "_用户";
        return name.isEmpty() ? "用户_" + string(user, "id").replace("-", "") : name;
    }

    private static String loginRole(Map<String, Object> user) {
        return "admin".equals(user.get("role")) ? "teacher" : string(user,"role");
    }

    private void insert(String id, String role, String username) {
        db.exec("INSERT INTO school_logins(user_id,login_role,username,username_key) VALUES(?,?,?,?)",
            id, role, username, key(username));
    }

    private static byte[] key(String username) {
        return username.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
    }
}
