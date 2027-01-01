package edu.course.library.controller;

import edu.course.library.TestSupport;
import edu.course.library.config.LoginAttemptTracker;
import jakarta.servlet.http.HttpSession;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** HTTP 测试：登录、会话、CSRF、权限、基本 REST API，避免只测 Service 忽略接口安全。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestSupport.class)
class ApiControllerTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired BCryptPasswordEncoder encoder;
    @Autowired TestSupport.MutableProbe probe;
    @Autowired LoginAttemptTracker tracker;
    @BeforeEach void reset(){probe.reset();tracker.resetAll();TestSupport.resetDatabase(jdbc,encoder);}
    private MockHttpSession readerSession() throws Exception {
        var result=mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
             .content("{\"account\":\"1001\",\"password\":\"Reader-Test#2026\"}"))
             .andExpect(status().isOk()).andReturn();
        return (MockHttpSession)result.getRequest().getSession(false);
    }
    private MockHttpSession adminSession() throws Exception {
        var result=mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
             .content("{\"account\":\"testadmin\",\"password\":\"TestAdmin-Only#2026\"}"))
             .andExpect(status().isOk()).andReturn();
        return (MockHttpSession)result.getRequest().getSession(false);
    }
    @Test void tc019_healthIsPublic() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk()).andExpect(jsonPath("$.data.service").value("UP"));
    }
    @Test void tc020_businessApiRequiresLogin() throws Exception {
        mvc.perform(get("/api/books")).andExpect(status().isUnauthorized());
    }
    @Test void tc021_invalidLoginRejected() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\"1001\",\"password\":\"wrong\"}"))
            .andExpect(status().isUnauthorized());
    }
    /** TC-003 / AC1.3：账号或密码为空，Bean Validation 拦截，返回 400，不进入口令校验。 */
    @Test void tc021a_emptyAccountOrPasswordRejected() throws Exception {
        // 账号为空
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\"\",\"password\":\"Reader-Test#2026\"}"))
            .andExpect(status().isBadRequest());
        // 密码为空
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\"1001\",\"password\":\"\"}"))
            .andExpect(status().isBadRequest());
    }
    /** TC-004 / AC1.4：账号不存在，按笼统失败处理，401 LOGIN_FAILED，不暴露账号是否存在。 */
    @Test void tc021b_unknownAccountRejectedAsGenericFailure() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"account\":\"99999\",\"password\":\"Whatever#2026\"}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("LOGIN_FAILED")));
    }
    @Test void tc022_searchWorksAfterLogin() throws Exception {
        mvc.perform(get("/api/books").param("keyword","三体").session(readerSession()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(2));
    }
    @Test void tc023_borrowWithoutCsrfIsForbidden() throws Exception {
        mvc.perform(post("/api/borrow").session(readerSession()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"barcode\":\"BC-0001\",\"readerCardNo\":\"1001\"}"))
            .andExpect(status().isForbidden());
    }
    @Test void tc024_borrowWithValidCsrfSucceeds() throws Exception {
        MockHttpSession session=readerSession();
        mvc.perform(post("/api/borrow").session(session)
            .header("X-CSRF-Token",session.getAttribute("CSRF_TOKEN"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"barcode\":\"BC-0001\",\"readerCardNo\":\"1001\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("BORROWED"));
    }
    @Test void tc025_readerCannotAccessAdminApi() throws Exception {
        mvc.perform(get("/api/admin/logs").session(readerSession())).andExpect(status().isForbidden());
    }
    @Test void tc026_adminCanListLogs() throws Exception {
        mvc.perform(get("/api/admin/logs").session(adminSession())).andExpect(status().isOk());
    }
    @Test void tc027_badBorrowBodyRejected() throws Exception {
        MockHttpSession session=readerSession();
        mvc.perform(post("/api/borrow").session(session).header("X-CSRF-Token",session.getAttribute("CSRF_TOKEN"))
            .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest());
    }
    @Test void tc030_adminPostRequiresCsrf() throws Exception {
        mvc.perform(post("/api/admin/readers/1/freeze").session(adminSession()))
            .andExpect(status().isForbidden());
    }
    @Test void tc028_renewalIsDisabledByDefault() throws Exception {
        MockHttpSession session=readerSession();
        mvc.perform(post("/api/borrow_records/1/renew").session(session)
            .header("X-CSRF-Token",session.getAttribute("CSRF_TOKEN")))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("RENEWAL_DISABLED")));
    }
    /** 管理台读者列表：供前端渲染冻结/解冻/注销按钮，且绝不能带出口令哈希。 */
    @Test void tc034_adminReaderListExposesStatusWithoutPasswordHash() throws Exception {
        mvc.perform(get("/api/admin/readers").session(adminSession()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].readerId").exists())
            .andExpect(jsonPath("$.data[0].cardNo").exists())
            .andExpect(jsonPath("$.data[0].status").exists())
            .andExpect(jsonPath("$.data[0].passwordHash").doesNotExist());
    }
}
