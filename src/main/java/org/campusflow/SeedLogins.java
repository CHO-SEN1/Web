package org.campusflow;

import static org.campusflow.Inputs.*;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class SeedLogins {
    private final Db db;
    private final AccountCredentials credentials;
    private final Path output;

    SeedLogins(Db db, AccountCredentials credentials, @Value("${campusflow.storage}") String storage) {
        this.db = db;
        this.credentials = credentials;
        this.output = Path.of(storage).toAbsolutePath().resolve("setup");
    }

    @Transactional
    public void migrate(Schools.School school) {
        if (db.one("SELECT name FROM app_settings WHERE name='school_number_login_v1'") != null) return;
        db.one("SELECT name FROM app_settings WHERE name='school_seed_v1' FOR UPDATE");
        if (db.one("SELECT name FROM app_settings WHERE name='school_number_login_v1'") != null) return;
        var lines = new ArrayList<String>();
        lines.add("学校\t身份\t学号或教师号\t姓名\t初始密码");
        var admin=db.one("""
            SELECT u.id,u.password,n.username FROM users u LEFT JOIN school_logins n ON n.user_id=u.id
            WHERE u.role='admin' AND u.active=TRUE ORDER BY u.created,u.id LIMIT 1
            """);
        if (admin != null && Auth.matches(SchoolSeed.INITIAL_PASSWORD,string(admin,"password"))) {
            String temporary=AccountCredentials.temporary("admin");
            credentials.replace(string(admin,"id"),Auth.password(temporary),true);
            lines.add(String.join("\t",school.name(),"学校管理员","",string(admin,"username"),temporary));
        }
        var accounts = db.list("""
            SELECT u.id,u.password,u.role,p.code,p.name FROM users u
            JOIN people p ON p.email=u.email AND p.kind=u.role
            WHERE (p.id LIKE ? OR p.id LIKE ?) ORDER BY p.kind,p.code
            ""","seed-"+school.id()+"-s-%","seed-"+school.id()+"-t-%");
        for (var user : accounts) {
            if (!Auth.matches(SchoolSeed.INITIAL_PASSWORD,string(user,"password"))) continue;
            String name = string(user,"name");
            String temporary = AccountCredentials.temporary(AccountCredentials.initials(name,""));
            credentials.replace(string(user,"id"),Auth.password(temporary),true);
            lines.add(String.join("\t",school.name(),"student".equals(user.get("role"))?"学生":"老师",
                string(user,"code"),name,temporary));
        }
        if (lines.size() > 1) {
            try {
                Files.createDirectories(output);
                Files.write(output.resolve("school-"+school.id()+"-initial-accounts.tsv"),lines);
            } catch (IOException e) {
                throw new UncheckedIOException("无法保存预置测试账号的初始密码",e);
            }
        }
        db.exec("UPDATE school_logins SET login_role='admin' WHERE user_id IN (SELECT id FROM users WHERE role='admin')");
        db.exec("INSERT INTO app_settings(name,setting_value) VALUES('school_number_login_v1',?)",school.id());
    }
}
