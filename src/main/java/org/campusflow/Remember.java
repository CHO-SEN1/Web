package org.campusflow;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
final class Remember {
    private static final String COOKIE = "CampusFlowLogin";
    private static final Duration DURATION = Duration.ofDays(30);
    private final Db db;
    private final boolean secure;

    Remember(Db db, @Value("${server.servlet.session.cookie.secure}") boolean secure) {
        this.db = db;
        this.secure = secure;
    }

    String issue(HttpServletResponse response, String user) {
        byte[] bytes=new byte[32];
        new SecureRandom().nextBytes(bytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.exec("DELETE FROM remember_tokens WHERE expires<?",System.currentTimeMillis());
        String digest = digest(token);
        db.exec("INSERT INTO remember_tokens(digest,user_id,expires) VALUES(?,?,?)",digest,user,System.currentTimeMillis()+DURATION.toMillis());
        var school=Schools.current();
        cookie(response,school.id() + "." + Schools.epoch(school) + "." + token,DURATION);
        return digest;
    }

    record Proof(String user, String digest) {}

    Proof restore(HttpServletRequest request) {
        var login=token(request);
        if(login==null || !login.school().equals(Schools.current())) return null;
        String digest = digest(login.value());
        var row=db.one("SELECT user_id FROM remember_tokens WHERE digest=? AND expires>?",digest,System.currentTimeMillis());
        return row==null?null:new Proof(Inputs.string(row,"user_id"),digest);
    }

    boolean valid(Proof proof) {
        return db.one("SELECT digest FROM remember_tokens WHERE digest=? AND user_id=? AND expires>?",
            proof.digest(),proof.user(),System.currentTimeMillis()) != null;
    }

    void retain(Proof proof) {
        db.exec("DELETE FROM remember_tokens WHERE user_id=? AND digest<>?",proof.user(),proof.digest());
    }

    void clear(HttpServletRequest request, HttpServletResponse response) {
        var login=token(request);
        if (login != null) Schools.within(login.school(),
            () -> db.exec("DELETE FROM remember_tokens WHERE digest=?",digest(login.value())));
        cookie(response,"",Duration.ZERO);
    }

    void revoke(String user) { db.exec("DELETE FROM remember_tokens WHERE user_id=?",user); }

    private void cookie(HttpServletResponse response,String value,Duration expires) {
        response.addHeader("Set-Cookie",ResponseCookie.from(COOKIE,value).httpOnly(true).sameSite("Lax")
            .secure(secure).path("/").maxAge(expires).build().toString());
    }

    private record LoginCookie(Schools.School school, String value) {}

    static Schools.School cookieSchool(HttpServletRequest request) {
        var login = token(request);
        return login == null ? null : login.school();
    }

    private static LoginCookie token(HttpServletRequest request) {
        if (request.getCookies() == null) return null;
        for (var cookie : request.getCookies()) {
            if (!COOKIE.equals(cookie.getName())) continue;
            String value = cookie.getValue();
            var parts = value.split("[.]",-1);
            if (parts.length != 3 || !parts[2].matches("[A-Za-z0-9_-]{43}")) continue;
            var school = Schools.find(parts[0]);
            if (school != null && Long.toString(Schools.epoch(school)).equals(parts[1])) return new LoginCookie(school,parts[2]);
        }
        return null;
    }

    private static String digest(String token) {
        try {
            byte[] value=MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(value);
        } catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
