package edu.course.library.controller;

import edu.course.library.TestSupport;
import edu.course.library.config.LoginAttemptTracker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** FR-02 账户锁定：连续失败 5 次锁 15 分钟，锁定期间正确密码也拒绝，成功后计数清零。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestSupport.class)
class LoginLockoutTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired BCryptPasswordEncoder encoder;
    @Autowired LoginAttemptTracker tracker;

    @BeforeEach void reset(){
        TestSupport.resetDatabase(jdbc,encoder);
        tracker.reset("1001");
        tracker.reset("1002");
        tracker.reset("1003");
    }

    private void fail(String account, String password) throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\""+account+"\",\"password\":\""+password+"\"}"))
            .andExpect(status().isUnauthorized());
    }

    @Test void lockAfterFiveConsecutiveFailures() throws Exception {
        // 前 4 次：普通密码错误，未锁定
        for (int i=0;i<4;i++){
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"account\":\"1002\",\"password\":\"wrong-"+i+"\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("LOGIN_FAILED")));
        }
        // 第 5 次：触发锁定，返回锁定错误码与剩余时间提示
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\"1002\",\"password\":\"wrong-5\"}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("ACCOUNT_LOCKED")))
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("分钟")));
    }

    @Test void lockedAccountRejectsCorrectPassword() throws Exception {
        // 先把 1003 打到锁定
        for (int i=0;i<5;i++) fail("1003","wrong-"+i);
        // 锁定后即使用正确密码，也一律拒绝并提示锁定
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\"1003\",\"password\":\"Reader-Test#2026\"}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("ACCOUNT_LOCKED")));
    }

    @Test void successfulLoginClearsFailureCount() throws Exception {
        // 先错 2 次
        fail("1001","wrong-a");
        fail("1001","wrong-b");
        // 正确登录成功，失败计数清零
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\"1001\",\"password\":\"Reader-Test#2026\"}"))
            .andExpect(status().isOk());
        // 成功后再连续错 4 次，累计应从 0 起算，尚未达到 5 次阈值，仍为普通密码错误
        for (int i=0;i<4;i++){
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"account\":\"1001\",\"password\":\"again-"+i+"\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("LOGIN_FAILED")));
        }
    }
}
