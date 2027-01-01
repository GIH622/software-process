package edu.course.library.config;

import java.time.Clock;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/**
 * FR-03 记住登录态：勾选后签发长效令牌，随 HttpOnly Cookie 下发；浏览器重开后凭令牌恢复身份。
 * 课程演示采用内存态，重启即失效；令牌随机不可猜，不含口令。
 */
@Component
public class RememberMeService {
    private final Clock clock;
    private final LibrarySettings settings;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, RememberEntry> tokens = new ConcurrentHashMap<>();

    public RememberMeService(Clock clock, LibrarySettings settings) {
        this.clock = clock;
        this.settings = settings;
    }

    /** 长效令牌对应的身份与过期时间。 */
    public record RememberEntry(String account, String role, String name, Long readerId, long expireAtMillis) { }

    /** 签发令牌并保存，返回 token 字符串。 */
    public String issue(String account, String role, String name, Long readerId) {
        byte[] secret = new byte[32];
        random.nextBytes(secret);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        long expireAt = clock.millis() + settings.rememberDays * 24L * 60 * 60 * 1000;
        tokens.put(token, new RememberEntry(account, role, name, readerId, expireAt));
        return token;
    }

    /** 校验令牌；有效返回身份条目，过期或不存在返回 null（并清理过期项）。 */
    public RememberEntry resolve(String token) {
        if (token == null || token.isBlank()) return null;
        RememberEntry entry = tokens.get(token);
        if (entry == null) return null;
        if (entry.expireAtMillis() <= clock.millis()) {
            tokens.remove(token);
            return null;
        }
        return entry;
    }

    /** 退出登录时吊销令牌，使其不再可用于恢复。 */
    public void revoke(String token) {
        if (token != null) tokens.remove(token);
    }
}
