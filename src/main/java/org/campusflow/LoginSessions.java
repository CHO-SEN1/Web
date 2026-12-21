package org.campusflow;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
final class LoginSessions {
    static final String REPLACED_CODE = "SESSION_REPLACED";
    static final String REPLACED_MESSAGE = "该账号已在其他设备登录，当前设备已退出。";
    private static final String LOGIN = LoginSessions.class.getName();
    private static final String CONFIRMATION = LOGIN + ".confirmation";
    private static final long CONFIRM_WINDOW = Duration.ofMinutes(2).toMillis();
    private final ConcurrentHashMap<Account,Binding> active = new ConcurrentHashMap<>();
    private final Object[] locks = new Object[64];
    private final Remember remember;

    LoginSessions(Remember remember) {
        this.remember = remember;
        Arrays.setAll(locks, i -> new Object());
    }

    record Account(String school, String id) {
        static Account school(String id) { return new Account(Schools.current().id(),id); }
        static Account platform() { return new Account("","platform"); }
        boolean isPlatform() { return school.isEmpty(); }
    }

    record Identity(Account account, String stamp, long epoch) {}

    record Confirmation(Identity identity, boolean remember, Binding previous, String token, long expiresAt) {}

    final class Binding implements HttpSessionBindingListener {
        final Account account;
        final long epoch;
        final String rememberedDigest;
        volatile String stamp;

        Binding(Identity identity, String rememberedDigest) {
            account = identity.account();
            epoch = identity.epoch();
            stamp = identity.stamp();
            this.rememberedDigest = rememberedDigest;
        }

        boolean matches(Identity identity) {
            return epoch == identity.epoch() && stamp.equals(identity.stamp());
        }

        @Override public void valueUnbound(HttpSessionBindingEvent event) { active.remove(account,this); }
    }

    Binding bound(HttpServletRequest request) {
        var session = request.getSession(false);
        return session != null && session.getAttribute(LOGIN) instanceof Binding binding ? binding : null;
    }

    boolean isCurrent(Binding binding) { return active.get(binding.account) == binding; }

    boolean replaced(HttpServletRequest request) {
        var binding = bound(request);
        return binding != null && !isCurrent(binding);
    }

    boolean platformActive(HttpServletRequest request) {
        var binding = bound(request);
        return binding != null && binding.account.isPlatform() && isCurrent(binding);
    }

    Problem unauthorized(HttpServletRequest request, String message) {
        return replaced(request) ? new Problem(HttpStatus.UNAUTHORIZED,REPLACED_MESSAGE,REPLACED_CODE)
            : new Problem(HttpStatus.UNAUTHORIZED,message);
    }

    void start(HttpServletRequest request, HttpServletResponse response, Identity identity, boolean persist,
            Confirmation confirmed, BooleanSupplier stillAllowed) {
        Account account = identity.account();
        synchronized (lock(account)) {
            if (!stillAllowed.getAsBoolean()) throw Inputs.bad("账号信息已变更，请重新登录");
            var current = live(identity);
            if (current != null && current != bound(request) && (confirmed == null || confirmed.previous() != current)) {
                String token = Db.id();
                request.getSession().setAttribute(CONFIRMATION,
                    new Confirmation(identity,persist,current,token,System.currentTimeMillis()+CONFIRM_WINDOW));
                throw new LoginInUse(token);
            }
            remember.clear(request,response);
            String digest = null;
            if (!account.isPlatform()) {
                remember.revoke(account.id());
                if (persist) digest = remember.issue(response,account.id());
            }
            var session = request.getSession(false);
            if (session != null) session.invalidate();
            install(request,new Binding(identity,digest));
        }
    }

    Confirmation confirm(HttpServletRequest request, String token, boolean platform) {
        var session = request.getSession(false);
        if (session != null) synchronized (session) {
            if (session.getAttribute(CONFIRMATION) instanceof Confirmation pending
                    && pending.identity().account().isPlatform() == platform && pending.token().equals(token)) {
                session.removeAttribute(CONFIRMATION);
                if (pending.expiresAt() > System.currentTimeMillis()) return pending;
            }
        }
        throw Inputs.bad("登录确认已失效，请重新输入密码");
    }

    Binding resume(HttpServletRequest request, Identity identity, Remember.Proof proof, BooleanSupplier stillAllowed) {
        synchronized (lock(identity.account())) {
            var current = live(identity);
            var existing = bound(request);
            if (existing != null) return existing == current ? existing : null;
            if (current != null && !proof.digest().equals(current.rememberedDigest)) return null;
            if (!remember.valid(proof) || !stillAllowed.getAsBoolean()) return null;
            remember.retain(proof);
            request.getSession();
            request.changeSessionId();
            var binding = new Binding(identity,proof.digest());
            install(request,binding);
            return binding;
        }
    }

    void changePassword(HttpServletRequest request, String stamp) {
        var binding = bound(request);
        if (binding == null) return;
        synchronized (lock(binding.account)) {
            if (!isCurrent(binding)) return;
            binding.stamp = stamp;
            request.changeSessionId();
        }
    }

    private Binding live(Identity identity) {
        var binding = active.get(identity.account());
        return binding != null && binding.matches(identity) ? binding : null;
    }

    private Object lock(Account account) { return locks[Math.floorMod(account.hashCode(),locks.length)]; }

    private void install(HttpServletRequest request, Binding binding) {
        var session = request.getSession();
        if (!binding.account.isPlatform()) session.setAttribute(Schools.SESSION_KEY,binding.account.school());
        session.setAttribute(LOGIN,binding);
        active.put(binding.account,binding);
    }
}

final class LoginInUse extends RuntimeException {
    final String token;

    LoginInUse(String token) {
        super("该账号已在其他设备登录。是否退出原设备并在这里登录？");
        this.token = token;
    }
}
