package com.insur.channel.customer;

import com.insur.channel.common.ChannelException;
import com.insur.channel.customer.mapper.CustomerMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 고객 가입과 로그인. 가입은 본인인증 결과(연계정보 CI)로 한 사람당 한 계정만 만든다.
 * 다른 모듈은 {@link #find(String)} 로 고객 이름·생년월일을 읽는다 (계정 테이블을 직접 읽지 않는다).
 */
@Service
public class CustomerService {

    public static final int MAX_FAILS = 5;
    public static final int LOCK_MINUTES = 10;

    private final CustomerMapper mapper;
    private final IdentityVerificationService idv;
    private final Clock clock;
    private final PasswordEncoder encoder = new BCryptPasswordEncoder();
    /** 없는 아이디도 같은 시간이 걸리게 비교할 가짜 해시 */
    private final String dummyHash;

    public CustomerService(CustomerMapper mapper, IdentityVerificationService idv, Clock clock) {
        this.mapper = mapper;
        this.idv = idv;
        this.clock = clock;
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    /** 다른 모듈에 주는 고객 정보 */
    public record CustomerInfo(String custNo, String loginId, String custNm, LocalDate birthDate, String phoneMask) {
    }

    /**
     * 가입한다.
     *
     * @throws ChannelException 아이디·비밀번호 형식(E-CUS-001), 아이디 중복(E-CUS-002), 이미 가입한 사람(E-CUS-003), 본인인증(E-IDV-005)
     */
    @Transactional
    public CustomerInfo signup(String idvId, String loginId, String password) {
        String id = loginId == null ? "" : loginId.trim().toLowerCase();
        if (!id.matches("[a-z][a-z0-9_]{3,19}")) {
            throw new ChannelException("E-CUS-001", "아이디는 영문 소문자로 시작하는 4~20자(영문 소문자, 숫자, _)로 정해 주세요.");
        }
        if (password == null || password.length() < 10 || password.length() > 64
                || !password.matches(".*[A-Za-z].*") || !password.matches(".*\\d.*")) {
            throw new ChannelException("E-CUS-001", "비밀번호는 영문과 숫자를 섞어 10~64자로 정해 주세요.");
        }
        IdentityVerificationService.Verified v = idv.consume(idvId);
        if (mapper.existsCi(v.ci())) {
            throw new ChannelException(HttpStatus.CONFLICT, "E-CUS-003", "이미 가입한 고객입니다. 로그인해 주세요.");
        }
        if (mapper.existsLoginId(id)) {
            throw new ChannelException(HttpStatus.CONFLICT, "E-CUS-002", "이미 쓰고 있는 아이디입니다.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        String custNo = String.format("C%09d", mapper.nextCustSeq());
        try {
            mapper.insertCustomer(CustomerMapper.Customer.builder()
                    .custNo(custNo).loginId(id).pwdHash(encoder.encode(password)).custNm(v.custNm()).birthDate(v.birthDate())
                    .phoneMask(v.phoneMask()).ci(v.ci()).statCd("10").regDt(now).updDt(now)
                    .build());
        } catch (DuplicateKeyException e) {   // 동시에 같은 아이디·같은 사람이 가입
            throw new ChannelException(HttpStatus.CONFLICT, "E-CUS-002", "이미 쓰고 있는 아이디이거나 가입한 고객입니다.");
        }
        return new CustomerInfo(custNo, id, v.custNm(), v.birthDate(), v.phoneMask());
    }

    /**
     * 아이디·비밀번호를 확인한다. 5번 연속 틀리면 10분 동안 잠근다.
     * 없는 아이디와 틀린 비밀번호는 같은 오류로 답한다 (아이디가 있는지 알려 주지 않는다).
     *
     * @throws ChannelException 틀림(E-CUS-004), 잠김·해지(E-CUS-005)
     */
    @Transactional(noRollbackFor = ChannelException.class)
    public CustomerInfo authenticate(String loginId, String password) {
        String id = loginId == null ? "" : loginId.trim().toLowerCase();
        String pw = password == null ? "" : password;
        Optional<CustomerMapper.Customer> found = mapper.lockByLoginId(id);
        if (found.isEmpty()) {
            encoder.matches(pw, dummyHash);
            throw badCredentials();
        }
        CustomerMapper.Customer c = found.get();
        LocalDateTime now = LocalDateTime.now(clock);
        if (!"10".equals(c.statCd())) {
            throw new ChannelException(HttpStatus.FORBIDDEN, "E-CUS-005", "쓸 수 없는 계정입니다. 고객센터로 문의해 주세요.");
        }
        if (c.lockUntil() != null && now.isBefore(c.lockUntil())) {
            throw new ChannelException(HttpStatus.FORBIDDEN, "E-CUS-005",
                    "비밀번호를 " + MAX_FAILS + "번 틀려 잠겼습니다. " + LOCK_MINUTES + "분 뒤에 다시 해 주세요.");
        }
        if (!encoder.matches(pw, c.pwdHash())) {
            int fails = (c.lockUntil() != null ? 0 : c.failCnt()) + 1;   // 잠금이 풀린 뒤에는 다시 센다
            boolean lock = fails >= MAX_FAILS;
            mapper.updateLoginResult(c.custNo(), lock ? 0 : fails, lock ? now.plusMinutes(LOCK_MINUTES) : null, null, now);
            throw badCredentials();
        }
        mapper.updateLoginResult(c.custNo(), 0, null, now, now);
        return toInfo(c);
    }

    /** 고객 정보 (없으면 빈 값) */
    @Transactional(readOnly = true)
    public Optional<CustomerInfo> find(String custNo) {
        return mapper.findByCustNo(custNo).map(CustomerService::toInfo);
    }

    private static CustomerInfo toInfo(CustomerMapper.Customer c) {
        return new CustomerInfo(c.custNo(), c.loginId(), c.custNm(), c.birthDate(), c.phoneMask());
    }

    private static ChannelException badCredentials() {
        return new ChannelException(HttpStatus.UNAUTHORIZED, "E-CUS-004", "아이디 또는 비밀번호가 맞지 않습니다.");
    }
}
