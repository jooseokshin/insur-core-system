package com.insur.channel.customer;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 본인인증과 가입 (로그인 전에 부른다). 로그인·로그아웃은 실행 모듈(channel-app)의 보안 설정과 함께 있다.
 */
@RestController
public class CustomerController {

    private final IdentityVerificationService idv;
    private final CustomerService customers;

    public CustomerController(IdentityVerificationService idv, CustomerService customers) {
        this.idv = idv;
        this.customers = customers;
    }

    public record IdvRequest(String name, LocalDate birthDate, String phone) {
    }

    /** devCode: 모의 본인인증이라 문자 대신 화면에 보여 줄 인증번호 */
    public record IdvTicket(String idvId, LocalDateTime expiresAt, String phoneMask, String devCode) {
    }

    public record IdvConfirm(String idvId, String code) {
    }

    public record SignupRequest(String idvId, String loginId, String password) {
    }

    public record Verified(boolean verified) {
    }

    @PostMapping("/api/idv/request")
    public IdvTicket request(@RequestBody IdvRequest req) {
        IdentityVerificationService.Ticket t = idv.request(req.name(), req.birthDate(), req.phone());
        return new IdvTicket(t.idvId(), t.expiresAt(), t.phoneMask(), t.devCode());
    }

    @PostMapping("/api/idv/confirm")
    public Verified confirm(@RequestBody IdvConfirm req) {
        idv.confirm(req.idvId(), req.code());
        return new Verified(true);
    }

    @PostMapping("/api/customers/signup")
    public CustomerService.CustomerInfo signup(@RequestBody SignupRequest req) {
        return customers.signup(req.idvId(), req.loginId(), req.password());
    }
}
