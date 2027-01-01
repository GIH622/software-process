package edu.course.library.config;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 登录失败计数与临时锁定（FR-02）：连续失败达阈值即锁定一段时间，锁定期间正确密码也拒绝。
 * 课程演示采用内存态；阈值与锁定时长统一取自 {@link LibrarySettings}。
 */
@Component
public class LoginAttemptTracker {
    private final Clock clock;
    private final LibrarySettings settings;
    private final Map<String, AttemptState> states = new ConcurrentHashMap<>();

    public LoginAttemptTracker(Clock clock, LibrarySettings settings) {
        this.clock = clock;
        this.settings = settings;
    }

    private static final class AttemptState {
        int failCount;
        long lockedUntilMillis;
    }

    /** 账号当前是否处于锁定期内。 */
    public boolean isLocked(String account) {
        AttemptState s = states.get(account);
        return s != null && s.lockedUntilMillis > clock.millis();
    }

    /** 剩余锁定秒数；未锁定返回 0。 */
    public long remainingSeconds(String account) {
        AttemptState s = states.get(account);
        if (s == null || s.lockedUntilMillis <= clock.millis()) return 0;
        return (s.lockedUntilMillis - clock.millis() + 999) / 1000;
    }

    /** 记录一次登录失败；累计达阈值则置锁定截止时间。已锁定期间不再重复累计。 */
    public void recordFailure(String account) {
        states.compute(account, (k, s) -> {
            if (s == null) s = new AttemptState();
            long now = clock.millis();
            if (s.lockedUntilMillis > now) return s;
            s.failCount++;
            if (s.failCount >= settings.loginMaxAttempts) {
                s.lockedUntilMillis = now + settings.lockMinutes * 60_000L;
            }
            return s;
        });
    }

    /** 登录成功：清空该账号的失败计数与锁定状态。 */
    public void recordSuccess(String account) {
        states.remove(account);
    }

    /** 测试/复位用：清空指定账号状态。 */
    public void reset(String account) {
        states.remove(account);
    }

    /** 测试/复位用：清空全部账号的失败计数与锁定状态，保证用例之间互不影响。 */
    public void resetAll() {
        states.clear();
    }
}
