package com.insur.channel.mobile;

import com.insur.channel.common.ChannelException;
import com.insur.channel.customer.CustomerService;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 앱 로그인. 웹과 같은 고객 계정(아이디·비밀번호, 5번 실패 10분 잠금)이고, 세션 대신 토큰 쌍을 준다.
 */
@RestController
public class MobileAuthController {

    private final MobileTokenService tokens;
    private final CustomerService customers;

    public MobileAuthController(MobileTokenService tokens, CustomerService customers) {
        this.tokens = tokens;
        this.customers = customers;
    }

    public record LoginRequest(String loginId, String password, String deviceName) {
    }

    public record RefreshRequest(String refreshToken, String deviceName) {
    }

    @PostMapping("/api/auth/token")
    public MobileTokenService.TokenPair login(@RequestBody LoginRequest req) {
        return tokens.login(req.loginId(), req.password(), req.deviceName());
    }

    @PostMapping("/api/auth/refresh")
    public MobileTokenService.TokenPair refresh(@RequestBody RefreshRequest req) {
        return tokens.refresh(req.refreshToken(), req.deviceName());
    }

    /** 리프레시 토큰으로 로그아웃 (액세스 토큰은 남은 몇 분 동안 유효하므로 앱이 지운다) */
    @PostMapping("/api/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestBody RefreshRequest req) {
        tokens.logout(req.refreshToken());
    }

    @GetMapping("/api/me")
    public CustomerService.CustomerInfo me(Principal principal) {
        return customers.find(principal.getName())
                .orElseThrow(() -> new ChannelException(HttpStatus.UNAUTHORIZED, "E-MOB-002", "로그인이 끝났습니다. 다시 로그인해 주세요."));
    }
}
