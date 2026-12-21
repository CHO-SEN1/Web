package org.campusflow;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;

final class Inputs {
    private Inputs() {}

    static String text(Map<String, ?> input, String key, int max) {
        Object value = input.get(key);
        String string = value == null ? "" : value.toString().strip();
        if (string.length() > max) throw bad(key + " 最多 " + max + " 个字符");
        return string;
    }

    static String required(Map<String, ?> input, String key, int max) {
        String value = text(input, key, max);
        if (value.isBlank()) throw bad("请填写 " + key);
        return value;
    }

    static String option(Map<String, ?> input, String key, String... choices) {
        String value = required(input, key, 50);
        if (!Set.of(choices).contains(value)) throw bad(key + " 的选项无效");
        return value;
    }

    static boolean flag(Map<String, ?> input, String key) {
        return Boolean.parseBoolean(text(input, key, 10));
    }

    static BigDecimal number(Map<String, ?> input, String key, int min, int max) {
        try {
            BigDecimal value = new BigDecimal(required(input, key, 24));
            if (value.compareTo(BigDecimal.valueOf(min)) >= 0 && value.compareTo(BigDecimal.valueOf(max)) <= 0) return value;
        } catch (NumberFormatException ignored) {}
        throw bad(key + " 须介于 " + min + " 与 " + max + " 之间");
    }

    static int integer(Map<String, ?> input, String key, int min, int max) {
        try {
            return number(input, key, min, max).intValueExact();
        } catch (ArithmeticException ex) {
            throw bad(key + " 需要整数");
        }
    }

    static LocalDate date(Map<String, ?> input, String key) {
        try { return LocalDate.parse(required(input, key, 10)); }
        catch (java.time.DateTimeException ex) { throw bad(key + " 的日期格式无效"); }
    }

    static LocalTime time(Map<String, ?> input, String key) {
        try { return LocalTime.parse(required(input, key, 8)); }
        catch (java.time.DateTimeException ex) { throw bad(key + " 的时间格式无效"); }
    }

    static LocalDateTime datetime(Map<String, ?> input, String key) {
        try { return LocalDateTime.parse(required(input, key, 24)); }
        catch (java.time.DateTimeException ex) { throw bad(key + " 的日期时间格式无效"); }
    }

    static String string(Map<String, Object> record, String key) {
        return record.get(key) == null ? "" : record.get(key).toString();
    }

    static boolean truth(Map<String, Object> record, String key) {
        return Boolean.TRUE.equals(record.get(key)) || "1".equals(string(record, key));
    }

    static Problem bad(String message) { return new Problem(HttpStatus.BAD_REQUEST, message); }
    static Problem forbidden() { return new Problem(HttpStatus.FORBIDDEN, "你没有权限执行此操作"); }
    static Problem missing() { return new Problem(HttpStatus.NOT_FOUND, "记录不存在或已归档"); }

    static Map<String, Object> exists(Map<String, Object> value) {
        if (value == null) throw missing();
        return value;
    }
}

final class Problem extends RuntimeException {
    final HttpStatus status;
    final String code;
    Problem(HttpStatus status, String message) {
        this(status,message,null);
    }
    Problem(HttpStatus status, String message, String code) {
        super(message);
        this.status = status;
        this.code = code;
    }
}
