package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/platform")
class Platform {
    private static final String ACCOUNT = "platform";
    private final Db db;
    private final Auth auth;
    private final LoginSessions sessions;
    private final SchoolDirectory directory;
    private final String initialPassword;
    private final boolean demo;

    Platform(Db db,Auth auth,LoginSessions sessions,SchoolDirectory directory,
            @Value("${campusflow.platform-password:}") String initialPassword,@Value("${campusflow.demo}") boolean demo) {
        this.db=db;
        this.auth=auth;
        this.sessions=sessions;
        this.directory=directory;
        this.initialPassword=initialPassword;
        this.demo=demo;
    }

    void bootstrap() {
        if (operator() != null) return;
        String password = demo && initialPassword.isBlank() ? "CampusFlowLocalDemo!" : initialPassword;
        if (password.isBlank()) {
            org.slf4j.LoggerFactory.getLogger(Platform.class).warn("Platform administrator is unavailable until CAMPUSFLOW_PLATFORM_PASSWORD is configured");
            return;
        }
        db.exec("INSERT INTO platform_operator(id,username,password) VALUES(?,?,?)",ACCOUNT,"platform-admin",Auth.password(password));
    }

    @PostMapping("/login")
    Map<String,Object> login(HttpServletRequest request,HttpServletResponse response,@RequestBody Map<String,Object> input) {
        Schools.within(Schools.BASE,() -> { auth.charge("platform:"+request.getRemoteAddr(),12,300); return null; });
        String username = required(input,"username",80);
        var row = operator();
        boolean matches = Auth.matches(required(input,"password",128),row == null ? Auth.DUMMY_PASSWORD : string(row,"password"));
        if (!matches || row == null || !username.equals(row.get("username"))) {
            throw new Problem(HttpStatus.UNAUTHORIZED,"平台管理员账号或密码有误");
        }
        var identity = new LoginSessions.Identity(LoginSessions.Account.platform(),string(row,"password"),0);
        return start(request,response,identity,null);
    }

    @PostMapping("/login/confirm")
    Map<String,Object> confirmLogin(HttpServletRequest request,HttpServletResponse response,@RequestBody Map<String,Object> input) {
        var pending = sessions.confirm(request,required(input,"confirmation",36),true);
        return start(request,response,pending.identity(),pending);
    }

    private Map<String,Object> start(HttpServletRequest request,HttpServletResponse response,LoginSessions.Identity identity,
            LoginSessions.Confirmation pending) {
        sessions.start(request,response,identity,false,pending,() -> {
            var row = operator();
            return row != null && identity.stamp().equals(row.get("password"));
        });
        return Map.of("platform",true,"user",Map.of(),"csrf",ApiSecurity.token(request),"sessionReplaced",false);
    }

    @PostMapping("/logout")
    Map<String,Object> logout(HttpServletRequest request) {
        require(request);
        request.getSession().invalidate();
        return Map.of("platform",false,"csrf",ApiSecurity.token(request));
    }

    @GetMapping("/schools")
    List<Map<String,Object>> schools(HttpServletRequest request) {
        require(request);
        return directory.list();
    }

    @PostMapping("/schools")
    Map<String,Object> create(HttpServletRequest request,@RequestBody Map<String,Object> input) {
        require(request);
        return directory.create(input);
    }

    @PostMapping("/schools/{id}/status")
    Map<String,Object> status(HttpServletRequest request,@PathVariable String id,@RequestBody Map<String,Object> input) {
        require(request);
        return directory.status(id,option(input,"state","active","inactive").equals("active"));
    }

    @PostMapping("/schools/{id}/administrator")
    Map<String,Object> assign(HttpServletRequest request,@PathVariable String id,@RequestBody Map<String,Object> input) {
        require(request);
        directory.administrator(id,input);
        return Map.of("ok",true);
    }

    @PostMapping("/schools/{id}/contact")
    Map<String,Object> contact(HttpServletRequest request,@PathVariable String id,@RequestBody Map<String,Object> input) {
        require(request);
        directory.updateContact(id,input);
        return Map.of("ok",true);
    }

    @PostMapping("/password")
    Map<String,Object> password(HttpServletRequest request,@RequestBody Map<String,Object> input) {
        var operator = require(request);
        Schools.within(Schools.BASE,() -> { auth.charge("platform:"+request.getRemoteAddr(),12,300); return null; });
        if (!Auth.matches(required(input,"current",128),string(operator,"password"))) throw bad("当前密码有误");
        String next = Auth.newPassword(input,operator);
        int updated = Schools.within(Schools.BASE,() -> db.exec("UPDATE platform_operator SET password=? WHERE id=? AND password=?",
            next,ACCOUNT,operator.get("password")));
        if (updated != 1) throw bad("管理员密码已变更，请重新登录");
        sessions.changePassword(request,next);
        return Map.of("ok",true);
    }

    Map<String,Object> require(HttpServletRequest request) {
        var binding = sessions.bound(request);
        var row = binding != null && binding.account.isPlatform() && sessions.isCurrent(binding) ? operator() : null;
        if (row == null || !row.get("password").equals(binding.stamp) || !sessions.isCurrent(binding)) {
            throw sessions.unauthorized(request,"请使用平台管理员账号登录");
        }
        return row;
    }

    private Map<String,Object> operator() {
        return Schools.within(Schools.BASE,() -> db.one("SELECT username,password FROM platform_operator WHERE id=?",ACCOUNT));
    }
}
