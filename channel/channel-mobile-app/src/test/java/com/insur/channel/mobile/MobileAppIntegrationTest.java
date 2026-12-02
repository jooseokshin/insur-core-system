package com.insur.channel.mobile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.insur.channel.coreclient.CoreApi;
import com.insur.channel.coreclient.FakeCoreApi;
import com.insur.channel.product.ProductCatalog;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * 모바일 앱 서버: 웹과 같은 본인인증·가입 → 토큰 로그인 → 청약(가입 경로 APP) → 내 계약, 리프레시 토큰 회전·재사용 감지·로그아웃,
 * 토큰 검증. 기간계는 가짜(FakeCoreApi), DB 는 실제 channel 스키마 (시험마다 롤백).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(MobileTestConfig.class)
@Transactional
class MobileAppIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    FakeCoreApi core;
    @Autowired
    ProductCatalog catalog;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    JwtEncoder encoder;

    static final LocalDate BIRTH = LocalDate.of(1990, 5, 1);

    @BeforeEach
    void setUp() {
        core.reset();
        catalog.evict();
    }

    static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, String body) {
        return b.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    static MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder b, String token) {
        return b.header("Authorization", "Bearer " + token);
    }

    /** 웹과 같은 본인인증·가입 API (CSRF 없이) */
    String signup(String loginId, String phone) throws Exception {
        String res = mvc.perform(json(post("/api/idv/request"), """
                {"name":"앱고객","birthDate":"%s","phone":"%s"}""".formatted(BIRTH, phone)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.idvId");
        mvc.perform(json(post("/api/idv/confirm"), """
                {"idvId":"%s","code":"%s"}""".formatted(id, JsonPath.read(res, "$.devCode")))).andExpect(status().isOk());
        String c = mvc.perform(json(post("/api/customers/signup"), """
                {"idvId":"%s","loginId":"%s","password":"pass123456a"}""".formatted(id, loginId)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(c, "$.custNo");
    }

    /** [accessToken, refreshToken] */
    String[] login(String loginId) throws Exception {
        String res = mvc.perform(json(post("/api/auth/token"), """
                {"loginId":"%s","password":"pass123456a","deviceName":"시험폰"}""".formatted(loginId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(600))
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andReturn().getResponse().getContentAsString();
        return new String[]{JsonPath.read(res, "$.accessToken"), JsonPath.read(res, "$.refreshToken")};
    }

    MvcResult refresh(String refreshToken) throws Exception {
        return mvc.perform(json(post("/api/auth/refresh"), "{\"refreshToken\":\"" + refreshToken + "\"}")).andReturn();
    }

    @Test
    void 앱_토큰으로_청약하면_가입_경로_APP_로_남고_세션은_만들지_않는다() throws Exception {
        String custNo = signup("appuser1", "01055550001");
        String[] t = login("appuser1");
        mvc.perform(bearer(get("/api/me"), t[0])).andExpect(status().isOk()).andExpect(jsonPath("$.custNo").value(custNo));

        LocalDate start = LocalDate.now().plusDays(3);
        String key = UUID.randomUUID().toString();
        String body = """
                {"prdCd":"TRV-T","startDate":"%s","endDate":"%s","rating":{"travelRegion":"ASIA","insuredAge":99},
                 "explanationConfirmed":true}""".formatted(start, start.plusDays(5));
        MvcResult r = mvc.perform(json(bearer(post("/api/applications"), t[0]).header("Idempotency-Key", key), body))
                .andExpect(status().isOk()).andReturn();
        assertThat(r.getRequest().getSession(false)).isNull();
        String no = JsonPath.read(r.getResponse().getContentAsString(), "$.contractNo");
        // 다시 보내도 한 번만 (웹과 같은 멱등)
        mvc.perform(json(bearer(post("/api/applications"), t[0]).header("Idempotency-Key", key), body))
                .andExpect(jsonPath("$.contractNo").value(no));
        assertThat(core.applies).hasSize(1);

        // 나이는 생년월일로 (화면이 보낸 99세가 아니다), 계약자 = 피보험자 = 본인
        CoreApi.ApplyRequest applied = core.applies.get(no);
        assertThat(applied.rating().insuredAge()).isEqualTo(Period.between(BIRTH, start).getYears());
        assertThat(applied.policyholderId()).isEqualTo(custNo);

        assertThat(jdbc.queryForObject("SELECT ENTRY_PATH FROM TB_CUST_CONTRACT WHERE CONTRACT_NO = ?", String.class, no)).isEqualTo("APP");
        mvc.perform(bearer(get("/api/my/contracts"), t[0])).andExpect(jsonPath("$[0].contractNo").value(no))
                .andExpect(jsonPath("$[0].entryPath").value("APP"));
        mvc.perform(bearer(post("/api/my/contracts/" + no + "/vacct"), t[0])).andExpect(jsonPath("$.account.vacctNo").value("56200000000099"));

        // 다른 고객: 남의 계약은 없는 계약과 같다
        signup("appuser2", "01055550002");
        String[] other = login("appuser2");
        mvc.perform(bearer(get("/api/my/contracts/" + no), other[0])).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("E-CTR-010"));
    }

    @Test
    void 웹에서_가입한_계약도_같은_고객이면_앱에서_보인다() throws Exception {
        String custNo = signup("appuser3", "01055550003");
        CoreApi.Applied web = core.apply("CH-web-0000000000000001", new CoreApi.ApplyRequest("04", "TRV-T", LocalDate.now().plusDays(2),
                LocalDate.now().plusDays(9), custNo, custNo, BigDecimal.TEN, null, null, List.of()));
        jdbc.update("""
                INSERT INTO TB_CUST_CONTRACT (CONTRACT_NO, CUST_NO, APPL_NO, PRD_CD, GLOBAL_TX_ID, EXPLAINED_DT, REG_DT, ENTRY_PATH)
                VALUES (?, ?, ?, 'TRV-T', 'CH-web-0000000000000001', ?, ?, 'WEB')""",
                web.contractNo(), custNo, web.applNo(), LocalDateTime.now(), LocalDateTime.now());
        String[] t = login("appuser3");
        mvc.perform(bearer(get("/api/my/contracts"), t[0])).andExpect(jsonPath("$[0].contractNo").value(web.contractNo()))
                .andExpect(jsonPath("$[0].entryPath").value("WEB"));
    }

    @Test
    void 리프레시_토큰은_쓸_때마다_바뀌고_쓴_토큰이_다시_오면_로그인_묶음을_끊는다() throws Exception {
        signup("appuser4", "01055550004");
        String[] t = login("appuser4");
        MvcResult first = refresh(t[1]);
        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        String r2 = JsonPath.read(first.getResponse().getContentAsString(), "$.refreshToken");
        String a2 = JsonPath.read(first.getResponse().getContentAsString(), "$.accessToken");
        assertThat(r2).isNotEqualTo(t[1]);
        mvc.perform(bearer(get("/api/me"), a2)).andExpect(status().isOk());

        // 이미 쓴 r1 이 다시 옴 → 탈취 의심: 묶음 전체를 끊는다 (정상 사용자가 가진 r2 도 못 쓴다)
        MvcResult reuse = refresh(t[1]);
        assertThat(reuse.getResponse().getStatus()).isEqualTo(401);
        assertThat((String) JsonPath.read(reuse.getResponse().getContentAsString(), "$.code")).isEqualTo("E-MOB-002");
        assertThat(refresh(r2).getResponse().getStatus()).isEqualTo(401);
        assertThat(jdbc.queryForList("""
                SELECT DISTINCT REVOKE_RSN FROM TB_MOB_REFRESH_TOKEN T JOIN TB_CUST C ON C.CUST_NO = T.CUST_NO
                 WHERE C.LOGIN_ID = 'appuser4'""", String.class)).containsExactly("REUSE");
        // 원문은 저장하지 않는다
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM TB_MOB_REFRESH_TOKEN WHERE TOKEN_HASH = ?", Integer.class, t[1])).isZero();
    }

    @Test
    void 로그아웃하면_리프레시_토큰을_못_쓰고_없는_토큰도_같은_답이다() throws Exception {
        signup("appuser5", "01055550005");
        String[] t = login("appuser5");
        mvc.perform(json(post("/api/auth/logout"), "{\"refreshToken\":\"" + t[1] + "\"}")).andExpect(status().isNoContent());
        assertThat(refresh(t[1]).getResponse().getStatus()).isEqualTo(401);
        mvc.perform(json(post("/api/auth/logout"), "{\"refreshToken\":\"nope\"}")).andExpect(status().isNoContent());
        assertThat(refresh("nope").getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void 비밀번호를_다섯번_틀리면_웹과_같이_잠긴다() throws Exception {
        signup("appuser6", "01055550006");
        for (int i = 0; i < 5; i++) {
            mvc.perform(json(post("/api/auth/token"), "{\"loginId\":\"appuser6\",\"password\":\"wrong-pass-1\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(json(post("/api/auth/token"), "{\"loginId\":\"appuser6\",\"password\":\"pass123456a\"}"))
                .andExpect(jsonPath("$.code").value("E-CUS-005"));
    }

    @Test
    void 토큰이_없거나_맞지_않으면_401_E_MOB_001() throws Exception {
        String custNo = signup("appuser7", "01055550007");
        mvc.perform(get("/api/my/contracts")).andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.startsWith("Bearer")))
                .andExpect(jsonPath("$.code").value("E-MOB-001"));
        String[] t = login("appuser7");
        // 리프레시 토큰을 액세스 토큰 자리에, 서명을 바꾼 토큰
        mvc.perform(bearer(get("/api/me"), t[1])).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get("/api/me"), t[0].substring(0, t[0].length() - 2) + "xx")).andExpect(status().isUnauthorized());
        // 같은 키라도 발급자가 다르거나 token_use 가 access 가 아니거나 만료된 것은 받지 않는다
        mvc.perform(bearer(get("/api/me"), token(custNo, "other-issuer", "access", Instant.now().plusSeconds(300))))
                .andExpect(status().isUnauthorized());
        mvc.perform(bearer(get("/api/me"), token(custNo, "insur-mobile", "refresh", Instant.now().plusSeconds(300))))
                .andExpect(status().isUnauthorized());
        mvc.perform(bearer(get("/api/me"), token(custNo, "insur-mobile", "access", Instant.now().minusSeconds(600))))
                .andExpect(status().isUnauthorized());
        mvc.perform(bearer(get("/api/me"), token(custNo, "insur-mobile", "access", Instant.now().plusSeconds(300))))
                .andExpect(status().isOk());
        // 상품·견적은 로그인 없이 (MCP 가 부르는 공개 API)
        mvc.perform(get("/api/products")).andExpect(status().isOk()).andExpect(jsonPath("$[0].product.prdCd").value("TRV-T"));
        mvc.perform(json(post("/api/quote"), "{\"prdCd\":\"TRV-T\",\"rating\":{\"travelRegion\":\"ASIA\",\"insuredAge\":30}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.quote.days").value(7));
        // 웹 전용 주소는 없다
        mvc.perform(get("/api/csrf")).andExpect(status().isUnauthorized());
    }

    String token(String sub, String issuer, String use, Instant exp) {
        Instant iat = exp.minusSeconds(600);
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(issuer).subject(sub).issuedAt(iat).expiresAt(exp).claim("token_use", use).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
