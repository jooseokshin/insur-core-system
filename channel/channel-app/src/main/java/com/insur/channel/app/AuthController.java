package com.insur.channel.app;

import com.insur.channel.customer.CustomerService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 고객 로그인·로그아웃. 로그인하면 세션 ID 를 바꾸고(세션 고정 공격 방지) 고객번호를 Principal 로 세션에 둔다.
 */
@RestController
public class AuthController {

    private final CustomerService customers;
    private final SecurityContextRepository repo;

    public AuthController(CustomerService customers, SecurityContextRepository repo) {
        this.customers = customers;
        this.repo = repo;
    }

    public record LoginRequest(String loginId, String password) {
    }

    public record Me(String custNo, String loginId, String custNm, java.time.LocalDate birthDate, String phoneMask) {
    }

    public record Csrf(String headerName, String token) {
    }

    /** 화면이 처음 열릴 때 부른다: CSRF 쿠키(XSRF-TOKEN)를 받는다 */
    @GetMapping("/api/csrf")
    public Csrf csrf(CsrfToken token) {
        return new Csrf(token.getHeaderName(), token.getToken());
    }

    @PostMapping("/api/auth/login")
    public Me login(@RequestBody LoginRequest req, HttpServletRequest request, HttpServletResponse response) {
        CustomerService.CustomerInfo c = customers.authenticate(req.loginId(), req.password());
        HttpSession old = request.getSession(false);
        if (old != null) {
            request.changeSessionId();
        }
        SecurityContext ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(c.custNo(), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + SecurityConfig.ROLE_CUSTOMER))));
        SecurityContextHolder.setContext(ctx);
        repo.saveContext(ctx, request, response);
        return new Me(c.custNo(), c.loginId(), c.custNm(), c.birthDate(), c.phoneMask());
    }

    @PostMapping("/api/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request) {
        HttpSession s = request.getSession(false);
        if (s != null) {
            s.invalidate();
        }
        SecurityContextHolder.clearContext();
    }

    @GetMapping("/api/me")
    public Me me(Principal principal) {
        CustomerService.CustomerInfo c = customers.find(principal.getName())
                .orElseThrow(() -> new com.insur.channel.common.ChannelException(HttpStatus.UNAUTHORIZED, "E-CUS-004", "다시 로그인해 주세요."));
        return new Me(c.custNo(), c.loginId(), c.custNm(), c.birthDate(), c.phoneMask());
    }
}
