package org.campusflow;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Controller
class Web {
    @GetMapping({"/", "/app", "/classroom", "/projector", "/platform", "/school-admin"})
    String index() { return "forward:/index.html"; }
}

@Configuration
class ApiSecurity implements WebMvcConfigurer {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> PUBLIC = Set.of("/api/session","/api/auth/status","/api/auth/login","/api/auth/login/confirm","/api/auth/logout",
        "/api/auth/recovery/request","/api/auth/recovery/code","/api/auth/recovery");
    private final Access access;
    ApiSecurity(Access access) { this.access=access; }

    static String token(HttpServletRequest request) {
        var session = request.getSession();
        synchronized (session) {
            if (session.getAttribute("csrf") instanceof String existing) return existing;
            byte[] bytes = new byte[32];
            RANDOM.nextBytes(bytes);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            session.setAttribute("csrf", token);
            return token;
        }
    }

    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
                res.setHeader("Cache-Control", "no-store");
                res.setHeader("X-Content-Type-Options", "nosniff");
                res.setHeader("X-Frame-Options", "SAMEORIGIN");
                String path = req.getRequestURI();
                if (!PUBLIC.contains(path) && !path.startsWith("/api/platform/")) access.actor(req);
                if (!Set.of("GET", "HEAD", "OPTIONS").contains(req.getMethod())) {
                    String supplied = req.getHeader("X-CSRF-Token");
                    if (supplied == null || !token(req).equals(supplied)) {
                        throw new Problem(HttpStatus.FORBIDDEN, "会话已刷新，请刷新页面后重试");
                    }
                }
                return true;
            }
        }).addPathPatterns("/api/**");
    }
}

@RestControllerAdvice
class ApiErrors {
    @ExceptionHandler(Problem.class)
    ResponseEntity<Map<String, String>> problem(Problem e) {
        var body = e.code == null ? Map.of("error",e.getMessage()) : Map.of("error",e.getMessage(),"code",e.code);
        return ResponseEntity.status(e.status).body(body);
    }

    @ExceptionHandler(LoginInUse.class)
    ResponseEntity<Map<String,String>> loginInUse(LoginInUse e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error",e.getMessage(),"code","LOGIN_IN_USE","confirmation",e.token));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> constraint() {
        return ResponseEntity.status(409).body(Map.of("error", "数据已存在或仍有记录引用，刷新后重试"));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, String>> largeFile() {
        return ResponseEntity.status(413).body(Map.of("error", "上传文件超过 32 MB"));
    }
}
