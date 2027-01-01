package edu.course.library.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 所有可配置业务值集中维护，不在 Service 内散落“魔法数字”。 */
@Component
public class LibrarySettings {
    @Value("${library.default-borrow-days:30}") public int borrowDays;
    @Value("${library.overdue-freeze-days:35}") public int freezeDays;
    @Value("${library.admin-account:admin}") public String adminAccount;
    @Value("${library.admin-password:}") public String adminPassword;
    @Value("${library.demo-reader-password:}") public String demoReaderPassword;
    @Value("${library.renewal-enabled:false}") public boolean renewalEnabled;
    @Value("${library.renewal-days:15}") public int renewalDays;
    @Value("${library.max-renewals:1}") public int maxRenewals;
    /** 同一账号连续登录失败达到该次数后临时锁定（FR-02）。 */
    @Value("${library.login-max-attempts:5}") public int loginMaxAttempts;
    /** 锁定时长（分钟）。 */
    @Value("${library.lock-minutes:15}") public int lockMinutes;
    /** 勾选"记住登录态"后长效 cookie 的有效天数（FR-03）。 */
    @Value("${library.remember-days:7}") public int rememberDays;
    /** 是否启用图形验证码校验（B3）；测试环境可关闭以保留既有回归。 */
    @Value("${library.captcha-enabled:true}") public boolean captchaEnabled;
}
