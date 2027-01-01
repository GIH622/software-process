package edu.course.library.controller;

import edu.course.library.TestSupport;
import edu.course.library.config.LoginAttemptTracker;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** FR-03 记住登录态：勾选后下发长效 cookie，浏览器重开凭 cookie 恢复，退出后吊销。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestSupport.class)
class RememberMeTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired BCryptPasswordEncoder encoder;
    @Autowired LoginAttemptTracker tracker;

    @BeforeEach void reset(){ tracker.resetAll(); TestSupport.resetDatabase(jdbc,encoder); }

    private MvcResult login(boolean remember) throws Exception {
        String body = "{\"account\":\"1001\",\"password\":\"Reader-Test#2026\",\"rememberMe\":"+remember+"}";
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk()).andReturn();
    }

    @Test void rememberLoginIssuesLongLivedCookie() throws Exception {
        MvcResult yes = login(true);
        Cookie remember = yes.getResponse().getCookie("REMEMBER_ME");
        org.junit.jupiter.api.Assertions.assertNotNull(remember);
        org.junit.jupiter.api.Assertions.assertTrue(remember.getMaxAge() > 0);

        MvcResult no = login(false);
        org.junit.jupiter.api.Assertions.assertNull(no.getResponse().getCookie("REMEMBER_ME"));
    }

    @Test void restoresSessionWithRememberCookieAfterBrowserReopen() throws Exception {
        MvcResult login = login(true);
        Cookie remember = login.getResponse().getCookie("REMEMBER_ME");
        // 丢弃原会话，仅携带长效 cookie，模拟关闭浏览器后重开
        mvc.perform(get("/api/auth/me").cookie(remember))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.role").value("READER"))
            .andExpect(jsonPath("$.data.account").value("1001"));
    }

    @Test void rememberCookieRevokedAfterLogout() throws Exception {
        MvcResult login = login(true);
        Cookie remember = login.getResponse().getCookie("REMEMBER_ME");
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        // 退出登录，吊销长效令牌（写操作需带 CSRF 头）
        String csrf = (String) session.getAttribute("CSRF_TOKEN");
        mvc.perform(post("/api/auth/logout").session(session).cookie(remember).header("X-CSRF-Token", csrf))
            .andExpect(status().isOk());
        // 退出后仅凭旧 cookie 不能再恢复身份
        mvc.perform(get("/api/auth/me").cookie(remember))
            .andExpect(status().isUnauthorized());
    }
}
