package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class Auth {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int ROUNDS = 210_000;
    static final String DUMMY_PASSWORD = password("dummy-password-1816");
    private final Db db;
    private final Access access;
    private final Remember remember;
    private final LoginSessions sessions;
    private final AccountCredentials credentials;
    private final AccountCodes codes;
    private final CampusMail mail;
    private final TransactionTemplate tx;
    private final boolean demo;
    private final String platformContactEmail;

    Auth(Db db, Access access, Remember remember, LoginSessions sessions, AccountCredentials credentials, AccountCodes codes, CampusMail mail,
            TransactionTemplate tx,@Value("${campusflow.demo}") boolean demo,
            @Value("${campusflow.platform-contact-email}") String platformContactEmail) {
        this.db=db;
        this.access=access;
        this.remember=remember;
        this.sessions=sessions;
        this.credentials=credentials;
        this.codes=codes;
        this.mail=mail;
        this.tx=tx;
        this.demo=demo;
        this.platformContactEmail=platformContactEmail.isBlank() ? "" : email(platformContactEmail);
    }

    static String email(String value) {
        String cleaned = value.strip().toLowerCase(Locale.ROOT);
        if (cleaned.length() > 254 || !cleaned.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) throw bad("请输入有效的邮箱地址");
        return cleaned;
    }

    static String password(String password) {
        if (password.length() < 8 || password.length() > 128) throw bad("密码长度需要在 8～128 字符之间");
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        var encoder = Base64.getUrlEncoder().withoutPadding();
        return encoder.encodeToString(salt) + "." + encoder.encodeToString(hash(password,salt));
    }

    private static byte[] hash(String password,byte[] salt) {
        var key = new PBEKeySpec(password.toCharArray(),salt,ROUNDS,256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(key).getEncoded(); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
        finally { key.clearPassword(); }
    }

    static boolean matches(String password,String encoded) {
        var parts = encoded.split("\\.");
        var decoder = Base64.getUrlDecoder();
        return MessageDigest.isEqual(decoder.decode(parts[1]),hash(password,decoder.decode(parts[0])));
    }

    @GetMapping("/session")
    Map<String,Object> session(HttpServletRequest request) {
        var result = new LinkedHashMap<String,Object>();
        var user = access.optional(request);
        var state = user == null ? Map.<String,Object>of() : credentials.state(user.id());
        result.put("user",user == null ? null : Map.of("id",user.id(),"name",user.name(),"role",user.role()));
        result.put("profile",user == null ? null : access.profile(user));
        result.put("verifiedEmail",string(state,"verified_email"));
        result.put("mustChange",truth(state,"must_change"));
        var avatar = user == null ? null : db.one("SELECT file_id FROM avatars WHERE user_id=?",user.id());
        result.put("avatar",avatar == null ? "" : avatar.get("file_id"));
        result.put("csrf",ApiSecurity.token(request));
        result.put("demo",demo);
        result.put("schools",Schools.choices());
        result.put("school",user == null ? null : Schools.current().id());
        result.put("platform",sessions.platformActive(request));
        result.put("sessionReplaced",sessions.replaced(request));
        return result;
    }

    @GetMapping("/auth/status")
    Map<String,Boolean> status(HttpServletRequest request) {
        return Map.of("sessionReplaced",sessions.replaced(request));
    }

    @PostMapping("/auth/login")
    Map<String,Object> login(HttpServletRequest request,HttpServletResponse response,@RequestBody Map<String,Object> input) {
        Schools.select(required(input,"school",8));
        charge("login:"+request.getRemoteAddr(),24,300);
        var user = account(input);
        boolean valid = matches(required(input,"password",128),user == null ? DUMMY_PASSWORD : string(user,"password"));
        long epoch = Schools.epoch(Schools.current());
        if (!valid || user == null || epoch < 0) {
            throw new Problem(HttpStatus.UNAUTHORIZED,"请核对学校、身份、编号、姓名和密码");
        }
        var identity = new LoginSessions.Identity(LoginSessions.Account.school(string(user,"id")),string(user,"password"),epoch);
        sessions.start(request,response,identity,flag(input,"remember") && !truth(user,"must_change"),null,
            () -> access.allowed(identity));
        return session(request);
    }

    @PostMapping("/auth/login/confirm")
    Map<String,Object> confirmLogin(HttpServletRequest request,HttpServletResponse response,@RequestBody Map<String,Object> input) {
        var pending = sessions.confirm(request,required(input,"confirmation",36),false);
        var identity = pending.identity();
        Schools.select(identity.account().school());
        sessions.start(request,response,identity,pending.remember(),pending,() -> access.allowed(identity));
        return session(request);
    }

    @PostMapping("/auth/logout")
    Map<String,Object> logout(HttpServletRequest request,HttpServletResponse response) {
        remember.clear(request,response);
        request.getSession().invalidate();
        return session(request);
    }

    private Map<String,Object> account(Map<String,Object> input) {
        String role = option(input,"role","student","teacher","admin");
        String name = required(input,"name",80);
        if ("admin".equals(role)) {
            return db.one("""
                SELECT u.id,u.password,s.verified_email,s.must_change,n.username AS name FROM school_logins n JOIN users u ON u.id=n.user_id
                LEFT JOIN account_security s ON s.user_id=u.id
                WHERE n.login_role='admin' AND u.role='admin' AND u.active=TRUE AND LOWER(n.username)=LOWER(?)
                """,name);
        }
        return db.one("""
            SELECT u.id,u.password,s.verified_email,s.must_change,p.code,p.name FROM people p JOIN users u ON u.email=p.email AND u.role=p.kind
            LEFT JOIN account_security s ON s.user_id=u.id
            WHERE p.kind=? AND p.code=? AND p.name=? AND p.archived=FALSE AND u.active=TRUE
            """,role,required(input,"number",64),name);
    }

    @PostMapping("/auth/recovery/request")
    Map<String,Object> requestReset(HttpServletRequest request,@RequestBody Map<String,Object> input) {
        Schools.select(required(input,"school",8));
        String role=option(input,"role","teacher","student","admin");
        boolean administrator=role.equals("admin");
        charge("reset-request:"+request.getRemoteAddr(),6,900);
        var person=account(input);
        if (person==null) throw bad(administrator?"请核对学校和管理员账号":"请核对学校、身份、编号和姓名");
        var school=Schools.entry(Schools.current().id());
        String identity=administrator?"学校管理员":role.equals("teacher")?"老师":"学生";
        String numberLabel=role.equals("teacher")?"教师号":"学号";
        String details=administrator?"管理员账号　"+string(person,"name"):
            numberLabel+"　"+string(person,"code")+"\n姓名　"+string(person,"name");
        String body=String.join("\n",
            administrator?"以下学校管理员申请重置密码，请核对本人身份后，在平台后台处理。":
                "以下 CampusFlow 用户申请重置密码，请核对本人身份后，在本校管理后台处理。",
            "",
            "学校　"+school.school().name()+"（"+school.code()+"）",
            "身份　"+identity,
            details,
            "申请时间　"+Db.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))+"（北京时间）");
        String recipient=administrator?platformContactEmail:school.contactEmail();
        if (!demo) {
            if (recipient.isBlank()) throw new Problem(HttpStatus.SERVICE_UNAVAILABLE,"管理员联系邮箱尚未配置");
            mail.requireConfigured();
        }
        String limitKey="reset-request-user:"+string(person,"id");
        charge(limitKey,1,300);
        try {
            if (!demo) {
                String subject=administrator?"CampusFlow 学校管理员密码重置申请":"CampusFlow 密码重置申请";
                mail.send(recipient,subject,body);
            }
        } catch (MailException e) {
            db.exec("DELETE FROM mail_limits WHERE address=?",limitKey);
            throw new Problem(HttpStatus.SERVICE_UNAVAILABLE,"申请邮件暂时发送失败，请稍后重试");
        }
        return Map.of("sent",true);
    }

    @PostMapping("/auth/recovery/code")
    Map<String,Object> recoveryCode(HttpServletRequest request,@RequestBody Map<String,Object> input) {
        Schools.select(required(input,"school",8));
        charge("recovery:"+request.getRemoteAddr(),12,900);
        var account = account(input);
        String address = account == null ? "" : string(account,"verified_email");
        if (address.isEmpty()) return Map.of("sent",false);
        return codes.send(string(account,"id"),address,"reset",string(account,"password"));
    }

    @PostMapping("/auth/recovery")
    Map<String,Object> recover(HttpServletRequest request,@RequestBody Map<String,Object> input) {
        Schools.select(required(input,"school",8));
        charge("confirm:"+request.getRemoteAddr(),24,900);
        var account = account(input);
        String address = account == null ? "" : string(account,"verified_email");
        if (address.isEmpty()) throw bad("无法通过邮箱验证，请联系学校管理员");
        String next = newPassword(input,account);
        String id = string(account,"id");
        codes.verify(id,address,"reset",required(input,"code",6),locked -> credentials.replace(id,next,false));
        return Map.of("ok",true);
    }

    @PostMapping("/profile/email/code")
    Map<String,Object> bindingCode(HttpServletRequest request,@RequestBody Map<String,Object> input) {
        var user = access.actor(request);
        charge("mail:"+request.getRemoteAddr(),12,900);
        String address = recoveryAddress(input);
        var row = exists(db.one("SELECT password FROM users WHERE id=?",user.id()));
        if (!matches(required(input,"current",128),string(row,"password"))) throw bad("当前密码有误");
        if (!string(credentials.state(user.id()),"verified_email").isEmpty()) throw bad("已绑定邮箱");
        return codes.send(user.id(),address,"bind",string(row,"password"));
    }

    @PostMapping("/profile/email")
    Map<String,Object> bindEmail(HttpServletRequest request,@RequestBody Map<String,Object> input) {
        var user = access.actor(request);
        String address = recoveryAddress(input);
        String current = required(input,"current",128);
        codes.verify(user.id(),address,"bind",required(input,"code",6),locked -> {
            if (!matches(current,string(locked,"password"))) throw bad("当前密码有误");
            if (!string(locked,"verified_email").isEmpty()) throw bad("已绑定邮箱");
            if (db.one("SELECT user_id FROM account_security WHERE verified_email=?",address) != null) {
                throw bad("该邮箱已被本校其他账号绑定");
            }
            if (credentials.state(user.id()).isEmpty()) {
                db.exec("INSERT INTO account_security(user_id,verified_email) VALUES(?,?)",user.id(),address);
            } else db.exec("UPDATE account_security SET verified_email=? WHERE user_id=?",address,user.id());
            db.audit(user.id(),"绑定验证邮箱",user.id());
        });
        return session(request);
    }

    private static String recoveryAddress(Map<String,Object> input) {
        String address = email(required(input,"email",254));
        if (address.endsWith(".invalid")) throw bad("请输入可接收邮件的邮箱");
        return address;
    }

    @PostMapping("/profile/password/code")
    Map<String,Object> passwordCode(HttpServletRequest request) {
        var user = access.actor(request);
        charge("mail:"+request.getRemoteAddr(),12,900);
        String address = string(credentials.state(user.id()),"verified_email");
        if (address.isEmpty()) throw bad("请联系学校管理员重置密码");
        var account = exists(db.one("SELECT password FROM users WHERE id=?",user.id()));
        return codes.send(user.id(),address,"change",string(account,"password"));
    }

    @PostMapping("/profile/password")
    Map<String,Object> changePassword(HttpServletRequest request,@RequestBody Map<String,Object> input) {
        var user = access.actor(request);
        String address = string(credentials.state(user.id()),"verified_email");
        if (address.isEmpty()) throw bad("请联系学校管理员重置密码");
        var account = exists(db.one("SELECT password FROM users WHERE id=?",user.id()));
        String next = newPassword(input,account);
        codes.verify(user.id(),address,"change",required(input,"code",6),locked -> {
            credentials.replace(user.id(),next,false);
            db.audit(user.id(),"通过邮箱验证修改密码",user.id());
        });
        sessions.changePassword(request,next);
        return session(request);
    }

    @PostMapping("/profile/initial-password")
    Map<String,Object> initialPassword(HttpServletRequest request,@RequestBody Map<String,Object> input) {
        var user = access.actor(request);
        charge("initial:"+request.getRemoteAddr(),24,900);
        String next = tx.execute(status -> {
            var row = codes.lock(user.id());
            if (!truth(row,"must_change")) throw bad("初始密码已更改");
            if (!string(row,"verified_email").isEmpty()) throw bad("请通过已绑定邮箱修改密码");
            if (!matches(required(input,"current",128),string(row,"password"))) throw bad("初始密码有误");
            String encoded = newPassword(input,row);
            credentials.replace(user.id(),encoded,false);
            db.audit(user.id(),"修改初始密码",user.id());
            return encoded;
        });
        sessions.changePassword(request,next);
        return session(request);
    }

    static String newPassword(Map<String,Object> input,Map<String,Object> account) {
        String next = required(input,"password",128);
        if (matches(next,string(account,"password"))) throw bad("新密码须与原密码不同");
        return password(next);
    }

    synchronized void charge(String address,int limit,int window) {
        long now = System.currentTimeMillis()/1000;
        var entry = db.one("SELECT * FROM mail_limits WHERE address=?",address);
        if (entry == null || now-((Number)entry.get("since_at")).longValue()>=window) {
            db.exec("INSERT INTO mail_limits(address,since_at,hits) VALUES(?,?,1) ON DUPLICATE KEY UPDATE since_at=VALUES(since_at),hits=1",address,now);
        } else {
            if (((Number)entry.get("hits")).intValue()>=limit) throw new Problem(HttpStatus.TOO_MANY_REQUESTS,"尝试过于频繁，请稍后重试");
            db.exec("UPDATE mail_limits SET hits=hits+1 WHERE address=?",address);
        }
    }
}
