package com.insur.channel.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.insur.channel.coreclient.FakeCoreApi;
import com.insur.channel.product.ProductCatalog;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.Period;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * 모의 본인인증 → 가입 → 로그인 → 청약 → 내 계약. 기간계는 가짜(FakeCoreApi), DB 는 실제 channel 스키마 (시험마다 롤백).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ChannelTestConfig.class)
@Transactional
class CustomerApplicationIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    FakeCoreApi core;
    @Autowired
    ProductCatalog catalog;
    @Autowired
    JdbcTemplate jdbc;

    static final LocalDate BIRTH = LocalDate.of(1990, 5, 1);

    @BeforeEach
    void setUp() {
        core.reset();
        catalog.evict();
    }

    MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, String body) {
        return b.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    /** 본인인증을 마친 idvId */
    String verified(String name, LocalDate birth, String phone) throws Exception {
        String res = mvc.perform(json(post("/api/idv/request"), """
                {"name":"%s","birthDate":"%s","phone":"%s"}""".formatted(name, birth, phone)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.idvId");
        mvc.perform(json(post("/api/idv/confirm"), """
                {"idvId":"%s","code":"%s"}""".formatted(id, JsonPath.read(res, "$.devCode")))).andExpect(status().isOk());
        return id;
    }

    String signup(String loginId, String phone) throws Exception {
        String id = verified("홍고객", BIRTH, phone);
        String res = mvc.perform(json(post("/api/customers/signup"), """
                {"idvId":"%s","loginId":"%s","password":"pass123456a"}""".formatted(id, loginId)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.custNo");
    }

    MockHttpSession login(String loginId) throws Exception {
        return (MockHttpSession) mvc.perform(json(post("/api/auth/login"), """
                {"loginId":"%s","password":"pass123456a"}""".formatted(loginId)))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }

    @Test
    void 인증번호를_다섯번_틀리면_다시_요청해야_한다() throws Exception {
        String res = mvc.perform(json(post("/api/idv/request"), """
                {"name":"홍고객","birthDate":"1990-05-01","phone":"01011112222"}""")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(res, "$.idvId");
        String code = JsonPath.read(res, "$.devCode");
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            mvc.perform(json(post("/api/idv/confirm"), "{\"idvId\":\"" + id + "\",\"code\":\"" + wrong + "\"}"))
                    .andExpect(jsonPath("$.code").value("E-IDV-003"));
        }
        mvc.perform(json(post("/api/idv/confirm"), "{\"idvId\":\"" + id + "\",\"code\":\"" + code + "\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("E-IDV-004"));
        // 휴대폰 원문은 저장하지 않는다
        assertThat(jdbc.queryForObject("SELECT PHONE_MASK FROM TB_IDV WHERE IDV_ID = ?", String.class, id)).isEqualTo("010-****-2222");
    }

    @Test
    void 만19세_미만은_본인인증을_받지_않는다() throws Exception {
        mvc.perform(json(post("/api/idv/request"), """
                {"name":"어린이","birthDate":"%s","phone":"01011112222"}""".formatted(LocalDate.now().minusYears(18))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("E-IDV-001"));
    }

    @Test
    void 본인인증은_한번만_쓰고_같은_사람은_한번만_가입한다() throws Exception {
        String id = verified("홍고객", BIRTH, "01033334444");
        mvc.perform(json(post("/api/customers/signup"), "{\"idvId\":\"" + id + "\",\"loginId\":\"cust_a\",\"password\":\"pass123456a\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.custNo").exists());
        mvc.perform(json(post("/api/customers/signup"), "{\"idvId\":\"" + id + "\",\"loginId\":\"cust_b\",\"password\":\"pass123456a\"}"))
                .andExpect(jsonPath("$.code").value("E-IDV-005"));
        String again = verified("홍고객", BIRTH, "010-3333-4444");   // 같은 사람 (CI 같음)
        mvc.perform(json(post("/api/customers/signup"), "{\"idvId\":\"" + again + "\",\"loginId\":\"cust_b\",\"password\":\"pass123456a\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("E-CUS-003"));
        String other = verified("김고객", BIRTH, "01055556666");
        mvc.perform(json(post("/api/customers/signup"), "{\"idvId\":\"" + other + "\",\"loginId\":\"cust_c\",\"password\":\"short1\"}"))
                .andExpect(jsonPath("$.code").value("E-CUS-001"));
    }

    @Test
    void 비밀번호를_다섯번_틀리면_잠긴다() throws Exception {
        signup("lock_me", "01077778888");
        for (int i = 0; i < 5; i++) {
            mvc.perform(json(post("/api/auth/login"), "{\"loginId\":\"lock_me\",\"password\":\"wrong123456\"}"))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("E-CUS-004"));
        }
        mvc.perform(json(post("/api/auth/login"), "{\"loginId\":\"lock_me\",\"password\":\"pass123456a\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("E-CUS-005"));
        mvc.perform(json(post("/api/auth/login"), "{\"loginId\":\"nobody\",\"password\":\"pass123456a\"}"))
                .andExpect(jsonPath("$.code").value("E-CUS-004"));
    }

    @Test
    void 청약은_본인_나이와_다시_산출한_보험료로_하고_재전송은_한번만_반영한다() throws Exception {
        String custNo = signup("apply_me", "01012120000");
        MockHttpSession s = login("apply_me");
        String key = UUID.randomUUID().toString();
        String body = """
                {"prdCd":"TRV-T","rating":{"travelRegion":"ASIA","insuredAge":20},"coverages":[{"cvrgCd":"TR003","isrdAmt":1000000}]%s}""";

        mvc.perform(json(post("/api/applications"), body.formatted("")).session(s).header("Idempotency-Key", key))
                .andExpect(jsonPath("$.code").value("E-APP-001"));
        String res = mvc.perform(json(post("/api/applications"), body.formatted(",\"explanationConfirmed\":true")).session(s)
                        .header("Idempotency-Key", key))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String no = JsonPath.read(res, "$.contractNo");
        mvc.perform(json(post("/api/applications"), body.formatted(",\"explanationConfirmed\":true")).session(s)
                        .header("Idempotency-Key", key))
                .andExpect(jsonPath("$.contractNo").value(no));
        assertThat(core.applies).hasSize(1);

        var applied = core.applies.get(no);
        LocalDate start = LocalDate.now().plusDays(1);
        assertThat(applied.rating().insuredAge()).as("고객이 적은 20 이 아니라 생년월일로 계산").isEqualTo(Period.between(BIRTH, start).getYears());
        assertThat(applied.policyholderId()).isEqualTo(custNo);
        assertThat(applied.insuredId()).isEqualTo(custNo);
        assertThat(applied.coverages()).extracting(c -> c.cvrgCd()).containsExactlyInAnyOrder("TR003", "TR001");   // 필수 담보를 채움
        assertThat(applied.totalPremium()).isEqualByComparingTo(applied.coverages().stream().map(c -> c.prem())
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));

        mvc.perform(get("/api/my/contracts").session(s)).andExpect(jsonPath("$[0].contractNo").value(no))
                .andExpect(jsonPath("$[0].entryPath").value("WEB"));
        assertThat(jdbc.queryForObject("SELECT ENTRY_PATH FROM TB_CUST_CONTRACT WHERE CONTRACT_NO = ?", String.class, no)).isEqualTo("WEB");
        mvc.perform(post("/api/my/contracts/" + no + "/vacct").with(csrf()).session(s))
                .andExpect(jsonPath("$.account.vacctNo").value("56200000000099"));

        // 다른 고객: 남의 계약은 없는 계약과 같고, 남의 멱등 키는 쓸 수 없다
        signup("other_me", "01034340000");
        MockHttpSession o = login("other_me");
        mvc.perform(get("/api/my/contracts/" + no).session(o)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("E-CTR-010"));
        mvc.perform(json(post("/api/applications"), body.formatted(",\"explanationConfirmed\":true")).session(o)
                .header("Idempotency-Key", key)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("E-APP-004"));
    }

    @Test
    void 실손은_신용정보_조회_동의가_있어야_한다() throws Exception {
        signup("med_me", "01056560000");
        MockHttpSession s = login("med_me");
        mvc.perform(json(post("/api/applications"), "{\"prdCd\":\"MED-T\",\"explanationConfirmed\":true}").session(s)
                .header("Idempotency-Key", UUID.randomUUID().toString())).andExpect(jsonPath("$.code").value("E-APP-002"));
        mvc.perform(json(post("/api/applications"), "{\"prdCd\":\"MED-T\",\"explanationConfirmed\":true,\"creditInfoConsent\":true}")
                .session(s).header("Idempotency-Key", UUID.randomUUID().toString())).andExpect(status().isOk());
        assertThat(core.applies.values()).singleElement().satisfies(a -> assertThat(a.creditInfoConsent()).isTrue());
    }

    @Test
    void 로그인하지_않으면_청약과_내_계약을_쓸_수_없고_CSRF_가_없으면_막는다() throws Exception {
        mvc.perform(get("/api/my/contracts")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/quote").contentType(MediaType.APPLICATION_JSON).content("{\"prdCd\":\"TRV-T\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(json(post("/api/quote"), "{\"prdCd\":\"TRV-T\",\"rating\":{\"travelRegion\":\"ASIA\",\"insuredAge\":30}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.request.endDate").value(LocalDate.now().plusDays(8).toString()));
    }

    @Test
    void 기간계가_안되면_503() throws Exception {
        catalog.onSale();
        core.down = true;
        mvc.perform(json(post("/api/quote"), "{\"prdCd\":\"TRV-T\"}"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("E-CHN-503"));
    }
}
