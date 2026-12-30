package org.campusflow;

import static org.campusflow.Inputs.*;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.ByteArrayResource;
import java.nio.charset.StandardCharsets;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class SchoolDirectory {
    private final String defaultContactEmail;
    private final Schools.SchoolDataSource dataSource;
    private final Db db;
    private final Usernames usernames;
    private final AccountCredentials credentials;
    private final TransactionTemplate tx;

    SchoolDirectory(Schools.SchoolDataSource dataSource, Db db, Usernames usernames,
            AccountCredentials credentials, TransactionTemplate tx,
            @Value("${campusflow.school-contact-email}") String defaultContactEmail) {
        this.dataSource = dataSource;
        this.db = db;
        this.usernames = usernames;
        this.credentials = credentials;
        this.tx = tx;
        this.defaultContactEmail = defaultContactEmail.isBlank() ? "" : Auth.email(defaultContactEmail);
    }

    void schema(String resource) {
        var source = "schema.sql".equals(resource)
            ? new ByteArrayResource(SchoolSql.scoped(SchoolSql.SCHEMA).getBytes(StandardCharsets.UTF_8))
            : new ClassPathResource(resource);
        var schema = new ResourceDatabasePopulator(source);
        schema.setSqlScriptEncoding("UTF-8");
        schema.execute(dataSource);
    }

    void initialize() {
        schema("platform-schema.sql");
        for (var school : Schools.ALL) {
            if (db.one("SELECT id FROM platform_schools WHERE id=?",school.id()) == null) {
                db.exec("INSERT INTO platform_schools(id,code,name,ready,active) VALUES(?,?,?,TRUE,TRUE)",
                    school.id(),"S"+school.id(),school.name());
            }
        }
        if (!defaultContactEmail.isEmpty()) {
            db.exec("UPDATE platform_schools SET contact_email=? WHERE contact_email=''",defaultContactEmail);
        }
        list().forEach(row -> Schools.publish(entry(row)));
    }

    List<Map<String,Object>> list() {
        return Schools.within(Schools.BASE,() -> db.list("SELECT * FROM platform_schools WHERE ready=TRUE ORDER BY id"));
    }

    synchronized Map<String,Object> create(Map<String,Object> input) {
        String code = required(input,"code",24).toUpperCase(Locale.ROOT);
        if (!code.matches("[A-Z0-9][A-Z0-9_-]{1,23}")) throw bad("学校代码须为 2–24 位字母、数字、下划线或连字符");
        String name = required(input,"name",100);
        String admin = adminName(input);
        String password = Auth.password(required(input,"password",128));
        var contact = contact(input);
        var found = Schools.within(Schools.BASE,() -> db.one("SELECT * FROM platform_schools WHERE code=? OR name=?",code,name));
        if (found != null && (truth(found,"ready") || !code.equals(found.get("code")) || !name.equals(found.get("name")))) {
            throw bad("学校名称或学校代码已被使用");
        }
        String id = found == null ? Db.id().substring(0,8) : string(found,"id");
        if (found == null) Schools.within(Schools.BASE,() -> db.exec(
            "INSERT INTO platform_schools(id,code,name,phone,contact_email) VALUES(?,?,?,?,?)",
            id,code,name,contact.phone(),contact.email()));
        var school = new Schools.School(id,name,"");
        try {
            Schools.within(school,() -> {
                schema("schema.sql");
                tx.executeWithoutResult(status -> {
                    db.exec("INSERT INTO schools(id,name) VALUES(?,?) ON DUPLICATE KEY UPDATE name=VALUES(name)",id,name);
                    assign(admin,password);
                });
                return null;
            });
        } catch (DataAccessException | IllegalStateException e) {
            org.slf4j.LoggerFactory.getLogger(SchoolDirectory.class).error("School provisioning failed for {}",id,e);
            throw new Problem(HttpStatus.SERVICE_UNAVAILABLE,"学校数据空间初始化失败。请稍后用同一学校代码重试。");
        }
        return Schools.within(Schools.BASE,() -> {
            db.exec("UPDATE platform_schools SET ready=TRUE,active=TRUE,phone=?,contact_email=? WHERE id=?",
                contact.phone(),contact.email(),id);
            return publish(id);
        });
    }

    synchronized Map<String,Object> status(String id, boolean active) {
        return Schools.within(Schools.BASE,() -> {
            if (truth(ready(id),"active") != active) {
                db.exec("UPDATE platform_schools SET active=?,epoch=epoch+1 WHERE id=?",active,id);
            }
            return publish(id);
        });
    }

    synchronized void administrator(String id, Map<String,Object> input) {
        String username = adminName(input);
        String password = Auth.password(required(input,"password",128));
        var contact = contact(input);
        var school = Schools.within(Schools.BASE,() -> entry(ready(id)).school());
        Schools.within(school,() -> tx.execute(status -> { assign(username,password); return null; }));
        Schools.within(Schools.BASE,() -> {
            db.exec("UPDATE platform_schools SET phone=?,contact_email=? WHERE id=?",contact.phone(),contact.email(),id);
            return publish(id);
        });
    }

    synchronized void updateContact(String id,Map<String,Object> input) {
        var value=contact(input);
        Schools.within(Schools.BASE,() -> {
            ready(id);
            db.exec("UPDATE platform_schools SET phone=?,contact_email=? WHERE id=?",value.phone(),value.email(),id);
            return publish(id);
        });
    }

    private Map<String,Object> publish(String id) {
        var row = ready(id);
        Schools.publish(entry(row));
        return row;
    }

    private Map<String,Object> ready(String id) {
        return exists(db.one("SELECT * FROM platform_schools WHERE id=? AND ready=TRUE",id));
    }

    static Schools.Entry entry(Map<String,Object> row) {
        String id = string(row,"id");
        var school = Schools.ALL.stream().filter(s -> s.id().equals(id)).findFirst()
            .orElse(new Schools.School(id,string(row,"name"),""));
        return new Schools.Entry(school,string(row,"code"),string(row,"phone"),string(row,"contact_email"),
            truth(row,"active"),((Number)row.get("epoch")).longValue());
    }

    private static String adminName(Map<String,Object> input) {
        String name = required(input,"admin",80);
        if (!name.matches("[a-zA-Z0-9_.-]{3,80}")) throw bad("管理员账号须为 3–80 位字母、数字、点、下划线或连字符");
        return name;
    }

    private record Contact(String phone,String email) {}
    private Contact contact(Map<String,Object> input) {
        String phone = text(input,"phone",32), email = text(input,"contactEmail",254);
        if (!phone.isEmpty() && (!phone.matches("[0-9+() -]{4,32}") || phone.chars().noneMatch(Character::isDigit))) {
            throw bad("请输入有效的管理员电话");
        }
        return new Contact(phone,email.isEmpty() ? defaultContactEmail : Auth.email(email));
    }

    private void assign(String username,String password) {
        var admin = db.one("SELECT id FROM users WHERE role='admin' ORDER BY created,id LIMIT 1 FOR UPDATE");
        String user = admin == null ? Db.id() : string(admin,"id");
        if (admin == null) {
            db.exec("INSERT INTO users(id,email,name,password,role) VALUES(?,?,?,?,'admin')",
                user,AccountCredentials.internalEmail(user),username,password);
            usernames.assign(user,"admin",username);
        } else {
            db.exec("UPDATE users SET name=?,active=TRUE WHERE id=?",username,user);
            usernames.rename(user,username);
            db.exec("UPDATE school_logins SET login_role='admin' WHERE user_id=?",user);
        }
        db.exec("UPDATE users SET active=FALSE WHERE role='admin' AND id<>?",user);
        credentials.replace(user,password,true);
        db.exec("UPDATE account_security SET verified_email=NULL WHERE user_id=?",user);
        db.audit(user,"分配学校管理员",username);
    }
}
