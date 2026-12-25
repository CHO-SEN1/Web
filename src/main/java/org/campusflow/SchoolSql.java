package org.campusflow;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;

final class SchoolSql {
    private static final Pattern TABLE = Pattern.compile("(?i)CREATE\\s+TABLE\\s+IF\\s+NOT\\s+EXISTS\\s+([a-z_][a-z0-9_]*)");
    private static final Pattern TOKEN = Pattern.compile("'(?:''|[^'])*'|\"(?:\"\"|[^\"])*\"|--[^\\r\\n]*|/\\*[\\s\\S]*?\\*/|[A-Za-z_][A-Za-z_0-9]*");
    static final String SCHEMA = readSchema();
    private static final Set<String> SCHOOL_TABLES = Collections.unmodifiableSet(
        TABLE.matcher(SCHEMA).results().map(match -> match.group(1).toLowerCase(Locale.ROOT)).collect(Collectors.toSet()));

    private SchoolSql() {}

    static boolean declaresTable(String table) { return SCHOOL_TABLES.contains(table.toLowerCase(Locale.ROOT)); }

    static String scoped(String sql) {
        String school = Schools.current().id();
        if (school.length() == 1) return sql;
        if (!school.matches("[a-f0-9]{8}")) throw new IllegalStateException("无效的学校数据空间");
        String prefix = "cf_" + school + "_";
        // Only identifiers defined by the bundled school schema receive a tenant prefix.
        // SQL parameters and quoted values are left intact.
        return TOKEN.matcher(sql).replaceAll(match -> {
            String token = match.group();
            String identifier = token.toLowerCase(Locale.ROOT);
            return java.util.regex.Matcher.quoteReplacement(SCHOOL_TABLES.contains(identifier) ? prefix + identifier : token);
        });
    }

    private static String readSchema() {
        try (var input = new ClassPathResource("schema.sql").getInputStream()) {
            return new String(input.readAllBytes(),StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("无法读取校园数据库结构",e);
        }
    }
}
