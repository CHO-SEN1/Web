package org.campusflow;

import static org.campusflow.Inputs.*;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class AccountCodes {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final byte[] key = RANDOM.generateSeed(32);
    private final Db db;
    private final TransactionTemplate tx;
    private final CampusMail mail;
    private final boolean demo;

    AccountCodes(Db db,TransactionTemplate tx,CampusMail mail,@Value("${campusflow.demo}") boolean demo) {
        this.db=db;
        this.tx=tx;
        this.mail=mail;
        this.demo=demo;
    }

    Map<String,Object> send(String user,String email,String purpose,String expectedPassword) {
        if (!demo) mail.requireConfigured();
        long now = System.currentTimeMillis()/1000;
        String code = String.format(Locale.ROOT,"%06d",RANDOM.nextInt(1_000_000));
        String digest = digest(user,email,purpose,code);
        tx.executeWithoutResult(status -> {
            var account = lock(user);
            if (!expectedPassword.equals(account.get("password"))) throw bad("账号信息已更新，请重新操作");
            if (!"bind".equals(purpose) && !email.equals(account.get("verified_email"))) throw bad("绑定邮箱已更新，请重新操作");
            var previous = db.one("SELECT sent FROM account_codes WHERE user_id=? AND purpose=?",user,purpose);
            if (previous != null && now-((Number)previous.get("sent")).longValue()<60) {
                throw new Problem(HttpStatus.TOO_MANY_REQUESTS,"请等 60 秒后重新获取验证码");
            }
            db.exec("""
                INSERT INTO account_codes(user_id,purpose,recipient,digest,sent,expires,attempts,credential_stamp) VALUES(?,?,?,?,?,?,0,?)
                ON DUPLICATE KEY UPDATE recipient=VALUES(recipient),digest=VALUES(digest),sent=VALUES(sent),
                    expires=VALUES(expires),attempts=0,credential_stamp=VALUES(credential_stamp)
                """,user,purpose,email,digest,now,now+600,expectedPassword);
        });
        if (demo) return Map.of("sent",true,"demoCode",code);
        try { mail.send(email,"CampusFlow 邮箱验证码","你的 CampusFlow 验证码为 "+code+"，10 分钟内有效。"); }
        catch (MailException e) {
            db.exec("DELETE FROM account_codes WHERE user_id=? AND purpose=? AND digest=?",user,purpose,digest);
            throw new Problem(HttpStatus.SERVICE_UNAVAILABLE,"邮件暂时发送失败，请稍后重试");
        }
        return Map.of("sent",true);
    }

    void verify(String user,String email,String purpose,String code,Consumer<Map<String,Object>> action) {
        if (!code.matches("[0-9]{6}")) throw bad("请输入 6 位验证码");
        boolean valid = Boolean.TRUE.equals(tx.execute(status -> {
            var account = lock(user);
            var row = db.one("SELECT * FROM account_codes WHERE user_id=? AND purpose=? FOR UPDATE",user,purpose);
            if (row == null || !email.equals(row.get("recipient")) || !account.get("password").equals(row.get("credential_stamp"))
                || (!"bind".equals(purpose) && !email.equals(account.get("verified_email")))
                || ((Number)row.get("expires")).longValue() < System.currentTimeMillis()/1000
                || ((Number)row.get("attempts")).intValue() >= 5) return false;
            db.exec("UPDATE account_codes SET attempts=attempts+1 WHERE user_id=? AND purpose=?",user,purpose);
            if (!MessageDigest.isEqual(digest(user,email,purpose,code).getBytes(StandardCharsets.UTF_8),
                string(row,"digest").getBytes(StandardCharsets.UTF_8))) return false;
            action.accept(account);
            db.exec("DELETE FROM account_codes WHERE user_id=? AND purpose=?",user,purpose);
            return true;
        }));
        if (!valid) throw bad("验证码有误、已过期或尝试次数已用完");
    }

    Map<String,Object> lock(String user) {
        return exists(db.one("""
            SELECT u.password,s.verified_email,s.must_change FROM users u
            LEFT JOIN account_security s ON s.user_id=u.id WHERE u.id=? AND u.active=TRUE FOR UPDATE
            """,user));
    }

    private String digest(String user,String email,String purpose,String code) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key,"HmacSHA256"));
            String input = Schools.current().id()+"\n"+user+"\n"+email+"\n"+purpose+"\n"+code;
            return HexFormat.of().formatHex(mac.doFinal(input.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
}
