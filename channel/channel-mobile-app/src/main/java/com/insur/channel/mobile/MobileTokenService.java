package com.insur.channel.mobile;

import com.insur.channel.common.ChannelException;
import com.insur.channel.customer.CustomerService;
import com.insur.channel.mobile.mapper.RefreshTokenMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 앱 로그인 토큰.
 * <ul>
 *     <li>액세스 토큰: HS256 JWT, 10분. sub = 고객번호, token_use = access, sid = 로그인 묶음 ID. 서버는 저장하지 않는다</li>
 *     <li>리프레시 토큰: 임의 32바이트(Base64URL). 서버에는 SHA-256 만 둔다. 쓸 때마다 새 토큰을 주고 쓴 토큰은 다시 못 쓴다(회전)</li>
 *     <li>쓴 리프레시 토큰이 다시 오면 누가 훔쳐 쓴 것으로 보고 그 로그인 묶음을 모두 끊는다 (재사용 감지, 고객은 다시 로그인)</li>
 *     <li>묶음은 처음 로그인 후 90일이 지나면 회전해도 끝난다</li>
 * </ul>
 */
@Slf4j
@Service
public class MobileTokenService {

    public static final String TOKEN_USE = "token_use";
    public static final String ACCESS = "access";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final CustomerService customers;
    private final RefreshTokenMapper mapper;
    private final JwtEncoder encoder;
    private final MobileTokenProperties props;
    private final Clock clock;

    public MobileTokenService(CustomerService customers, RefreshTokenMapper mapper, JwtEncoder encoder, MobileTokenProperties props,
                              Clock clock) {
        this.customers = customers;
        this.mapper = mapper;
        this.encoder = encoder;
        this.props = props;
        this.clock = clock;
    }

    /** tokenType 은 Bearer, expiresIn 은 액세스 토큰 남은 초 */
    public record TokenPair(String tokenType, String accessToken, long expiresIn, String refreshToken, LocalDateTime refreshExpiresAt,
                            CustomerService.CustomerInfo customer) {
    }

    /**
     * 아이디·비밀번호로 로그인한다. 잠금(5번 실패 10분)은 웹과 같은 CustomerService 규칙이다.
     *
     * 실패 횟수가 남도록 업무 오류로는 되돌리지 않는다 (CustomerService.authenticate 와 같은 noRollbackFor).
     *
     * @throws ChannelException E-CUS-004 아이디·비밀번호 틀림, E-CUS-005 잠김
     */
    @Transactional(noRollbackFor = ChannelException.class)
    public TokenPair login(String loginId, String password, String deviceNm) {
        CustomerService.CustomerInfo c = customers.authenticate(loginId, password);
        LocalDateTime now = LocalDateTime.now(clock);
        String family = UUID.randomUUID().toString();
        return issue(c, family, device(deviceNm), now, now.plus(props.familyTtl()));
    }

    /**
     * 리프레시 토큰을 새 토큰 쌍으로 바꾼다. 거절은 모두 E-MOB-002 (401, 다시 로그인) 하나로 답한다.
     * 재사용을 감지하면 묶음을 끊은 것은 남기고(noRollbackFor) 거절한다.
     */
    @Transactional(noRollbackFor = ChannelException.class)
    public TokenPair refresh(String refreshToken, String deviceNm) {
        LocalDateTime now = LocalDateTime.now(clock);
        RefreshTokenMapper.RefreshToken row = find(refreshToken);
        if (row.revokedDt() != null) {
            throw relogin();
        }
        if (row.usedDt() != null) {
            int n = mapper.revokeFamily(row.familyId(), "REUSE", now);
            log.warn("쓴 리프레시 토큰이 다시 왔습니다. 로그인 묶음을 끊습니다: cust={} family={} revoked={}", row.custNo(), row.familyId(), n);
            throw relogin();
        }
        if (!now.isBefore(row.expiresDt()) || !now.isBefore(row.familyExpiresDt())) {
            throw relogin();
        }
        CustomerService.CustomerInfo c = customers.find(row.custNo()).orElseThrow(MobileTokenService::relogin);
        mapper.markUsed(row.tokenId(), now);
        return issue(c, row.familyId(), deviceNm == null || deviceNm.isBlank() ? row.deviceNm() : device(deviceNm), now,
                row.familyExpiresDt());
    }

    /** 로그아웃: 그 로그인 묶음의 리프레시 토큰을 모두 끊는다. 없는 토큰이어도 똑같이 성공으로 답한다 */
    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        mapper.findForUpdateByHash(hash(refreshToken))
                .ifPresent(r -> mapper.revokeFamily(r.familyId(), "LOGOUT", LocalDateTime.now(clock)));
    }

    private TokenPair issue(CustomerService.CustomerInfo c, String family, String deviceNm, LocalDateTime now, LocalDateTime familyExpires) {
        String raw = randomToken();
        LocalDateTime refreshExpires = now.plus(props.refreshTtl());
        if (refreshExpires.isAfter(familyExpires)) {
            refreshExpires = familyExpires;
        }
        mapper.insert(new RefreshTokenMapper.RefreshToken(null, family, c.custNo(), hash(raw), deviceNm, now, refreshExpires, familyExpires,
                null, null, null));
        Instant issuedAt = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(props.issuer())
                .subject(c.custNo())
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(props.accessTtl()))
                .id(UUID.randomUUID().toString())
                .claim(TOKEN_USE, ACCESS)
                .claim("sid", family)
                .build();
        String access = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new TokenPair("Bearer", access, props.accessTtl().toSeconds(), raw, refreshExpires, c);
    }

    private RefreshTokenMapper.RefreshToken find(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank() || refreshToken.length() > 100) {
            throw relogin();
        }
        return mapper.findForUpdateByHash(hash(refreshToken)).orElseThrow(MobileTokenService::relogin);
    }

    static ChannelException relogin() {
        return new ChannelException(HttpStatus.UNAUTHORIZED, "E-MOB-002", "로그인이 끝났습니다. 다시 로그인해 주세요.");
    }

    private static String device(String deviceNm) {
        if (deviceNm == null || deviceNm.isBlank()) {
            return null;
        }
        String d = deviceNm.strip();
        return d.length() > 100 ? d.substring(0, 100) : d;
    }

    static String randomToken() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
