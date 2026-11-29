package com.insur.channel.customer;

import com.insur.channel.common.ChannelException;
import com.insur.channel.customer.mapper.CustomerMapper;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 모의 본인인증 (휴대폰 문자 인증 흉내). 실제로는 본인인증 기관이 이름·생년월일·휴대폰을 확인하고 연계정보(CI)를 준다.
 * <ul>
 *     <li>요청: 6자리 인증번호를 만들고 해시만 저장한다. 모의라서 문자를 보내지 않고 응답에 인증번호를 담아 준다(devCode).</li>
 *     <li>확인: 3분 안에, 5번까지 틀릴 수 있다. 맞으면 연계정보(이름|생년월일|휴대폰 의 HMAC)를 만든다.</li>
 *     <li>인증 결과는 가입에 한 번만, 인증 후 30분 안에만 쓴다.</li>
 * </ul>
 * 휴대폰 번호 원문은 저장하지 않는다 (가림 값과 HMAC 만).
 */
@Slf4j
@Service
@EnableConfigurationProperties(IdentityVerificationProperties.class)
public class IdentityVerificationService {

    public static final int CODE_VALID_MINUTES = 3;
    public static final int RESULT_VALID_MINUTES = 30;
    public static final int MAX_TRIES = 5;
    public static final int MIN_AGE = 19;

    private final CustomerMapper mapper;
    private final IdentityVerificationProperties props;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public IdentityVerificationService(CustomerMapper mapper, IdentityVerificationProperties props, Clock clock) {
        this.mapper = mapper;
        this.props = props;
        this.clock = clock;
    }

    /** 본인인증 요청 결과. devCode 는 모의 본인인증에서만 준다 (실제라면 문자로 간다) */
    public record Ticket(String idvId, LocalDateTime expiresAt, String phoneMask, String devCode) {
    }

    /** 가입에 쓰는 본인인증 결과 */
    public record Verified(String custNm, LocalDate birthDate, String phoneMask, String ci) {
    }

    /**
     * 인증번호를 보낸다(모의).
     *
     * @throws ChannelException 이름·생년월일·휴대폰 형식 오류, 만 19세 미만(E-IDV-001)
     */
    @Transactional
    public Ticket request(String name, LocalDate birthDate, String phone) {
        String nm = name == null ? "" : name.trim();
        String digits = phone == null ? "" : phone.replaceAll("[^0-9]", "");
        LocalDate today = LocalDate.now(clock);
        if (nm.length() < 2 || nm.length() > 20 || birthDate == null || !birthDate.isBefore(today) || !digits.matches("01[016789]\\d{7,8}")) {
            throw new ChannelException("E-IDV-001", "이름(2~20자), 생년월일, 휴대폰 번호(010 으로 시작하는 10~11자리)를 확인해 주세요.");
        }
        if (Period.between(birthDate, today).getYears() < MIN_AGE) {
            throw new ChannelException("E-IDV-001", "다이렉트 가입은 만 " + MIN_AGE + "세 이상만 할 수 있습니다.");
        }
        String code = String.format("%06d", random.nextInt(1_000_000));
        LocalDateTime now = LocalDateTime.now(clock);
        String idvId = UUID.randomUUID().toString();
        String mask = digits.substring(0, 3) + "-****-" + digits.substring(digits.length() - 4);
        mapper.insertIdv(CustomerMapper.Idv.builder()
                .idvId(idvId).custNm(nm).birthDate(birthDate).phoneMask(mask).phoneHash(hmac("PHONE|" + digits))
                .codeHash(sha256(idvId + "|" + code)).expiresAt(now.plusMinutes(CODE_VALID_MINUTES)).regDt(now)
                .build());
        log.info("모의 본인인증 요청: {} {}", idvId, mask);
        return new Ticket(idvId, now.plusMinutes(CODE_VALID_MINUTES), mask, code);
    }

    /**
     * 인증번호를 확인한다.
     *
     * @throws ChannelException 없거나 만료(E-IDV-002), 인증번호 틀림(E-IDV-003), 5번 틀림(E-IDV-004)
     */
    @Transactional(noRollbackFor = ChannelException.class)
    public void confirm(String idvId, String code) {
        CustomerMapper.Idv idv = mapper.lockIdv(idvId == null ? "" : idvId)
                .orElseThrow(() -> new ChannelException("E-IDV-002", "본인인증 요청이 없습니다. 처음부터 다시 해 주세요."));
        LocalDateTime now = LocalDateTime.now(clock);
        if (idv.verifiedDt() != null) {
            return;   // 이미 확인함 (화면이 다시 보낸 경우)
        }
        if (idv.tryCnt() >= MAX_TRIES) {
            throw new ChannelException(HttpStatus.TOO_MANY_REQUESTS, "E-IDV-004", "인증번호를 여러 번 틀렸습니다. 처음부터 다시 해 주세요.");
        }
        if (now.isAfter(idv.expiresAt())) {
            throw new ChannelException("E-IDV-002", "인증번호 유효 시간(" + CODE_VALID_MINUTES + "분)이 지났습니다. 다시 요청해 주세요.");
        }
        if (code == null || !MessageDigest.isEqual(sha256(idvId + "|" + code.trim()).getBytes(StandardCharsets.UTF_8),
                idv.codeHash().getBytes(StandardCharsets.UTF_8))) {
            int tries = idv.tryCnt() + 1;
            mapper.updateIdvTry(idvId, tries);
            throw new ChannelException("E-IDV-003", "인증번호가 맞지 않습니다. (" + (MAX_TRIES - tries) + "번 남음)");
        }
        String ci = hmac("CI|" + idv.custNm() + "|" + idv.birthDate() + "|" + idv.phoneHash());
        mapper.markIdvVerified(idvId, ci, now);
    }

    /**
     * 가입에 쓸 본인인증 결과를 가져오고 사용 처리한다. 가입 트랜잭션 안에서 부른다.
     *
     * @throws ChannelException 인증하지 않았거나 이미 썼거나 30분이 지남(E-IDV-005)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Verified consume(String idvId) {
        LocalDateTime now = LocalDateTime.now(clock);
        CustomerMapper.Idv idv = mapper.lockIdv(idvId == null ? "" : idvId)
                .filter(i -> i.verifiedDt() != null && i.usedDt() == null && !now.isAfter(i.verifiedDt().plusMinutes(RESULT_VALID_MINUTES)))
                .orElseThrow(() -> new ChannelException("E-IDV-005", "본인인증을 마치지 않았거나 시간이 지났습니다. 본인인증을 다시 해 주세요."));
        mapper.markIdvUsed(idvId, now);
        return new Verified(idv.custNm(), idv.birthDate(), idv.phoneMask(), idv.ci());
    }

    private String hmac(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.ciSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
