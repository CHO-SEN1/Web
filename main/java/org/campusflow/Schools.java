package org.campusflow;

import static org.campusflow.Inputs.bad;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration(proxyBeanMethods = false)
class Schools {
    record School(String id, String name, String surname) {}
    record Entry(School school, String code, String phone, String contactEmail, boolean active, long epoch) {}
    static final List<School> ALL = List.of(
        new School("1", "海岳大学", "林"), new School("2", "青岚大学", "陈"),
        new School("3", "云川理工大学", "周"), new School("4", "明川学院", "许"),
        new School("5", "星海师范大学", "顾")
    );
    static final School BASE = ALL.get(0);
    static final String SESSION_KEY = "campusflowSchool";
    static final String EPOCH_KEY = "campusflowSchoolEpoch";
    private static final ThreadLocal<School> ACTIVE = new ThreadLocal<>();
    private static final Map<String,Entry> DIRECTORY = new ConcurrentHashMap<>();

    static void publish(Entry entry) { DIRECTORY.put(entry.school().id(), entry); }
    static Entry entry(String id) { return DIRECTORY.get(id); }
    static School find(String id) {
        var entry = entry(id);
        return entry == null || !entry.active() ? null : entry.school();
    }
    static School current() {
        var school = ACTIVE.get();
        return school == null ? BASE : school;
    }
    static void select(String id) {
        var school = find(id);
        if (school == null) throw bad("请选择已开通的学校");
        ACTIVE.set(school);
    }
    static long epoch(School school) {
        var entry = entry(school.id());
        return entry == null || !entry.active() ? -1 : entry.epoch();
    }
    static <T> T within(School school, Supplier<T> work) {
        var previous = ACTIVE.get();
        ACTIVE.set(school);
        try { return work.get(); }
        finally {
            if (previous == null) ACTIVE.remove();
            else ACTIVE.set(previous);
        }
    }
    static List<Map<String,String>> choices() {
        return DIRECTORY.values().stream().filter(Entry::active)
            .sorted(Comparator.comparing(entry -> entry.school().id()))
            .map(entry -> Map.of("id",entry.school().id(),"name",entry.school().name(),"code",entry.code(),
                "phone",entry.phone(),"contactEmail",entry.contactEmail())).toList();
    }

    @Bean(destroyMethod = "close")
    SchoolDataSource dataSource(@Value("${spring.datasource.url}") String base,
            @Value("${spring.datasource.username}") String username,
            @Value("${spring.datasource.password}") String password) {
        return new SchoolDataSource(base,username,password);
    }

    static final class SchoolDataSource extends AbstractDataSource implements AutoCloseable {
        private final String base;
        private final String username;
        private final String password;
        private final Map<String,HikariDataSource> pools = new ConcurrentHashMap<>();
        SchoolDataSource(String base, String username, String password) {
            this.base = base;
            this.username = username;
            this.password = password;
            pool(BASE.id());
        }
        private HikariDataSource pool(String id) {
            return pools.computeIfAbsent(id, key -> {
                var config = new HikariConfig();
                config.setJdbcUrl(url(key));
                config.setUsername(username);
                config.setPassword(password);
                config.setMinimumIdle(0);
                config.setMaximumPoolSize(4);
                config.setPoolName("campusflow-school-" + key);
                return new HikariDataSource(config);
            });
        }
        private String url(String id) {
            if (BASE.id().equals(id)) return base;
            if (!id.matches("[0-9a-f]{1,8}")) throw new IllegalArgumentException("无效的数据库编号");
            int options = base.indexOf(base.startsWith("jdbc:h2:") ? ';' : '?');
            String path = options < 0 ? base : base.substring(0,options);
            return path + "_school_" + id + (options < 0 ? "" : base.substring(options));
        }
        private HikariDataSource currentPool() {
            String id = current().id();
            return pool(id.length() == 1 ? id : BASE.id());
        }
        @Override public Connection getConnection() throws SQLException { return currentPool().getConnection(); }
        @Override public Connection getConnection(String user,String pass) throws SQLException {
            return currentPool().getConnection(user,pass);
        }
        @Override public void close() { pools.values().forEach(HikariDataSource::close); }
    }

    @Component
    static final class RequestScope extends OncePerRequestFilter {
        @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                FilterChain chain) throws ServletException, IOException {
            var session = request.getSession(false);
            var school = session == null ? null : find(String.valueOf(session.getAttribute(SESSION_KEY)));
            if (school == null) school = Remember.cookieSchool(request);
            if (school != null) ACTIVE.set(school);
            try { chain.doFilter(request, response); }
            finally { ACTIVE.remove(); }
        }
    }
}
