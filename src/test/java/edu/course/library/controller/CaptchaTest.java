package edu.course.library.controller;

import edu.course.library.TestSupport;
import edu.course.library.config.LoginAttemptTracker;
import org.junit.jupiter.api.Assertions;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** B3 图形验证码：下发 PNG、错误码拒绝、正确码放行、一次一用。本类单独开启验证码开关。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestSupport.class)
@TestPropertySource(properties = "library.captcha-enabled=true")
class CaptchaTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired BCryptPasswordEncoder encoder;
    @Autowired LoginAttemptTracker tracker;

    @BeforeEach void reset(){ tracker.resetAll(); TestSupport.resetDatabase(jdbc,encoder); }

    private MockHttpSession fetchCaptcha() throws Exception {
        MvcResult result = mvc.perform(get("/api/auth/captcha"))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("image/png"))
            .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    @Test void captchaImageIssuedIntoSession() throws Exception {
        MockHttpSession session = fetchCaptcha();
        Assertions.assertNotNull(session.getAttribute("CAPTCHA"));
        Assertions.assertNotNull(session.getAttribute("CAPTCHA_EXPIRE"));
    }

    @Test void loginRejectsWrongCaptcha() throws Exception {
        MockHttpSession session = fetchCaptcha();
        mvc.perform(post("/api/auth/login").session(session).contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\"1001\",\"password\":\"Reader-Test#2026\",\"captcha\":\"ZZZZ\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("CAPTCHA_INVALID")));
    }

    @Test void loginAcceptsCorrectCaptcha() throws Exception {
        MockHttpSession session = fetchCaptcha();
        String code = (String) session.getAttribute("CAPTCHA");
        mvc.perform(post("/api/auth/login").session(session).contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\"1001\",\"password\":\"Reader-Test#2026\",\"captcha\":\"" + code + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.role").value("READER"));
    }

    @Test void captchaIsSingleUseAndMissingIsRejected() throws Exception {
        MockHttpSession session = fetchCaptcha();
        String code = (String) session.getAttribute("CAPTCHA");
        // 第一次用掉验证码（故意输错，校验后即作废）
        mvc.perform(post("/api/auth/login").session(session).contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\"1001\",\"password\":\"Reader-Test#2026\",\"captcha\":\"ZZZZ\"}"))
            .andExpect(status().isBadRequest());
        // 同一 session 旧码已作废，再带原答案也视为失效
        mvc.perform(post("/api/auth/login").session(session).contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\"1001\",\"password\":\"Reader-Test#2026\",\"captcha\":\"" + code + "\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("CAPTCHA_EXPIRED")));
        // 完全不携带验证码
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\"1001\",\"password\":\"Reader-Test#2026\"}"))
            .andExpect(status().isBadRequest());
    }
}
