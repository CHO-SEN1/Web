package org.campusflow;

import static org.campusflow.Inputs.*;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.Map;
import net.sourceforge.pinyin4j.PinyinHelper;
import org.springframework.stereotype.Component;

@Component
class AccountCredentials {
    record Initial(String role,String code,String name,String password) {}
    private static final SecureRandom RANDOM = new SecureRandom();
    private final Db db;
    private final Remember remember;

    AccountCredentials(Db db,Remember remember) {
        this.db = db;
        this.remember = remember;
    }

    static String internalEmail(String id) {
        return id + "@accounts.campusflow.invalid";
    }

    static String initials(String name,String override) {
        if (!override.isEmpty()) {
            if (!override.matches("[A-Za-z]{1,32}")) throw bad("姓名拼音缩写须为 1–32 个英文字母");
            return override.toLowerCase(Locale.ROOT);
        }
        var result = new StringBuilder();
        for (int offset=0; offset<name.length();) {
            int cp = name.codePointAt(offset);
            offset += Character.charCount(cp);
            if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN) {
                var readings = cp <= Character.MAX_VALUE ? PinyinHelper.toHanyuPinyinStringArray((char)cp) : null;
                if (readings == null || readings.length == 0) throw bad("姓名包含需人工确认读音的字，请填写姓名拼音缩写");
                result.append(readings[0].charAt(0));
            } else if (cp <= 127 && Character.isLetter(cp)) {
                result.append(Character.toLowerCase(cp));
                while (offset < name.length() && name.charAt(offset) <= 127 && Character.isLetter(name.charAt(offset))) offset++;
            }
        }
        if (result.isEmpty() || result.length() > 32) throw bad("请填写姓名拼音缩写");
        return result.toString();
    }

    static String temporary(String initials) {
        // The reserved prefix marks this 18-digit value as synthetic. Only its suffix is used.
        String simulated = "000000" + String.format(Locale.ROOT,"%06d%06d",RANDOM.nextInt(1_000_000),RANDOM.nextInt(1_000_000));
        return "@" + initials + simulated.substring(12);
    }

    Initial open(Map<String,Object> person,String override) {
        String email = string(person,"email"), role = string(person,"kind");
        String name = string(person,"name"), code = string(person,"code");
        var existing = db.one("SELECT id,role FROM users WHERE email=?",email);
        if (existing != null) {
            if (!role.equals(existing.get("role"))) throw bad("该档案邮箱已关联不同身份的账号");
            return null;
        }
        String password = temporary(initials(name,override));
        String id = Db.id();
        db.exec("INSERT INTO users(id,email,name,password,role) VALUES(?,?,?,?,?)",id,email,name,Auth.password(password),role);
        db.exec("INSERT INTO account_security(user_id,must_change) VALUES(?,TRUE)",id);
        return new Initial(role,code,name,password);
    }

    Map<String,Object> state(String user) {
        var row = db.one("SELECT verified_email,must_change FROM account_security WHERE user_id=?",user);
        return row == null ? Map.of() : row;
    }

    void replace(String user,String encoded,boolean mustChange) {
        db.exec("UPDATE users SET password=? WHERE id=?",encoded,user);
        db.exec("""
            INSERT INTO account_security(user_id,must_change) VALUES(?,?)
            ON DUPLICATE KEY UPDATE must_change=VALUES(must_change)
            """,user,mustChange);
        db.exec("DELETE FROM account_codes WHERE user_id=?",user);
        remember.revoke(user);
    }
}
