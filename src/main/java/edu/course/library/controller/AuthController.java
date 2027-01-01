package edu.course.library.controller;

import edu.course.library.config.LibrarySettings;
import edu.course.library.config.LoginAttemptTracker;
import edu.course.library.config.RememberMeService;
import edu.course.library.dto.ApiResult;
import edu.course.library.dto.Forms;
import edu.course.library.exception.BusinessException;
import edu.course.library.mapper.ReaderMapper;
import edu.course.library.model.Reader;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

/**
 * 简单 Session 登录：管理员密码只从环境变量读取；读者口令一律 BCrypt 校验。
 * 旧库 MD5 兼容已随 2026-10-23 旧库退役（sql/10_retire_legacy_migration.sql）移除。
 * 绝不在响应、日志或 GitHub 中暴露密码。
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private static final String REMEMBER_COOKIE="REMEMBER_ME";
    private final ReaderMapper readers;
    private final BCryptPasswordEncoder encoder;
    private final LibrarySettings config;
    private final LoginAttemptTracker tracker;
    private final RememberMeService rememberMe;
    private final SecureRandom random=new SecureRandom();
    public AuthController(ReaderMapper readers,BCryptPasswordEncoder encoder,LibrarySettings config,
                          LoginAttemptTracker tracker,RememberMeService rememberMe){
        this.readers=readers;this.encoder=encoder;this.config=config;this.tracker=tracker;
        this.rememberMe=rememberMe;
    }

    private static String findCookie(HttpServletRequest request,String name){
        Cookie[] cookies=request.getCookies();
        if(cookies==null) return null;
        for(Cookie c:cookies) if(name.equals(c.getName())) return c.getValue();
        return null;
    }
    @PostMapping("/login")
    public ApiResult<Forms.LoginInfo> login(@Valid @RequestBody Forms.Login form,HttpServletRequest request,
                                            HttpServletResponse response){
        String account=form.account();
        if(tracker.isLocked(account)){
            long mins=Math.max(1,(tracker.remainingSeconds(account)+59)/60);
            throw new BusinessException(HttpStatus.UNAUTHORIZED,"ACCOUNT_LOCKED","账号已锁定，请 "+mins+" 分钟后再试");
        }
        String role;String display;Long readerId=null;
        boolean adminMatched=account.equals(config.adminAccount) && !config.adminPassword.isBlank()
            && MessageDigest.isEqual(form.password().getBytes(StandardCharsets.UTF_8),
                config.adminPassword.getBytes(StandardCharsets.UTF_8));
        if(adminMatched) {
            role="ADMIN";display="管理员";
        } else {
            Reader reader=readers.findByCard(account);
            String stored=reader==null?null:reader.passwordHash();
            boolean denied=reader==null || "INACTIVE".equals(reader.status())
                || stored==null || !stored.startsWith("$2") || !encoder.matches(form.password(),stored);
            if(denied){
                tracker.recordFailure(account);
                if(tracker.isLocked(account)){
                    long mins=Math.max(1,(tracker.remainingSeconds(account)+59)/60);
                    throw new BusinessException(HttpStatus.UNAUTHORIZED,"ACCOUNT_LOCKED","账号已锁定，请 "+mins+" 分钟后再试");
                }
                throw new BusinessException(HttpStatus.UNAUTHORIZED,"LOGIN_FAILED","账号或密码错误");
            }
            role="READER";display=reader.name();readerId=reader.id();
        }
        tracker.recordSuccess(account);
        // 旧会话失效后再创建新会话，降低会话固定风险。
        HttpSession previous=request.getSession(false);
        if(previous!=null)previous.invalidate();
        HttpSession session=request.getSession(true);
        byte[] secret=new byte[32];random.nextBytes(secret);
        String csrf=Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        session.setAttribute("ROLE",role);session.setAttribute("ACCOUNT",form.account());
        session.setAttribute("NAME",display);session.setAttribute("CSRF_TOKEN",csrf);
        if(readerId!=null)session.setAttribute("READER_ID",readerId);
        // 勾选"记住登录态"：下发长效令牌 cookie，浏览器重开后凭它恢复身份（FR-03）。
        if(Boolean.TRUE.equals(form.rememberMe())){
            String token=rememberMe.issue(form.account(),role,display,readerId);
            Cookie cookie=new Cookie(REMEMBER_COOKIE,token);
            cookie.setPath("/");cookie.setHttpOnly(true);
            cookie.setMaxAge(config.rememberDays*24*60*60);
            response.addCookie(cookie);
        }
        return ApiResult.ok(new Forms.LoginInfo(role,form.account(),display,csrf));
    }
    @GetMapping("/me")
    public ApiResult<Forms.LoginInfo> me(HttpSession session,HttpServletRequest request){
        String role=(String)session.getAttribute("ROLE");
        if(role!=null){
            return ApiResult.ok(new Forms.LoginInfo(role,(String)session.getAttribute("ACCOUNT"),
                (String)session.getAttribute("NAME"),(String)session.getAttribute("CSRF_TOKEN")));
        }
        // 会话已过期/浏览器重开：凭长效 cookie 恢复身份（FR-03）。
        RememberMeService.RememberEntry entry=rememberMe.resolve(findCookie(request,REMEMBER_COOKIE));
        if(entry==null) throw new BusinessException(HttpStatus.UNAUTHORIZED,"AUTH_REQUIRED","请先登录");
        HttpSession restored=request.getSession(true);
        restored.setAttribute("ROLE",entry.role());restored.setAttribute("ACCOUNT",entry.account());
        restored.setAttribute("NAME",entry.name());
        if(entry.readerId()!=null)restored.setAttribute("READER_ID",entry.readerId());
        byte[] secret=new byte[32];random.nextBytes(secret);
        String csrf=Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        restored.setAttribute("CSRF_TOKEN",csrf);
        return ApiResult.ok(new Forms.LoginInfo(entry.role(),entry.account(),entry.name(),csrf));
    }
    @PostMapping("/logout")
    public ApiResult<String> logout(HttpSession session,HttpServletRequest request,HttpServletResponse response){
        String token=findCookie(request,REMEMBER_COOKIE);
        rememberMe.revoke(token);
        if(token!=null){
            Cookie cleared=new Cookie(REMEMBER_COOKIE,null);
            cleared.setPath("/");cleared.setMaxAge(0);
            response.addCookie(cleared);
        }
        session.invalidate();
        return ApiResult.ok("已退出登录");
    }
}
