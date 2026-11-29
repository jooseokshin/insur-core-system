package com.insur.insurcoresystem.service.vacct;

import static com.insur.insurcoresystem.ext.FixedLengthCodec.CHARSET;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.insur.insurcoresystem.common.security.Roles;
import com.insur.insurcoresystem.common.security.TestAuth;
import com.insur.insurcoresystem.ext.bank.BankLayouts;
import com.insur.insurcoresystem.ext.fep.FepHeader;
import com.insur.insurcoresystem.ext.fep.FepInbound;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

/**
 * 보험료 가상계좌: 배정, 은행 입금 통지(V100) 수납·거절·재전송, 회수와 번호 재사용, 권한.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VirtualAccountIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));

    @Autowired
    MockMvc mockMvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    FepInbound fepInbound;

    private final RequestPostProcessor agent = TestAuth.as("E-AG-VAC", Roles.AGENT);
    private final RequestPostProcessor otherAgent = TestAuth.as("E-AG-OTHER", Roles.AGENT);
    private final RequestPostProcessor operator = TestAuth.as("E-OP-VAC", Roles.OPERATOR);
    private final RequestPostProcessor underwriter = TestAuth.as("E-UW-VAC", Roles.UNDERWRITER);
    private final RequestPostProcessor admin = TestAuth.as("E-AD-VAC", Roles.ADMIN);

    private String contract(String stat, String regEmpId) {
        String no = "VAC-" + UUID.randomUUID().toString().substring(0, 8);
        jdbc.update("""
                INSERT INTO TB_CTR_LGD (CONTRACT_NO, APPL_NO, INSR_CLS_CD, CTR_STAT_CD, START_DATE, END_DATE, POLICYHOLDER_ID, INSURED_ID,
                                        TOTAL_PREMIUM, SYS_REG_DT, REG_EMP_ID)
                VALUES (?, ?, '01', ?, ?, ?, 'C1', 'C1', 300000, NOW(), ?)
                """, no, "APP-" + no, stat, TODAY.plusDays(1), TODAY.plusDays(366), regEmpId);
        return no;
    }

    private ResultActions call(String path, RequestPostProcessor auth, String body) throws Exception {
        return mockMvc.perform(post(path).with(auth).contentType(MediaType.APPLICATION_JSON)
                .content("{ \"header\": { \"globalTxId\": \"tx-" + UUID.randomUUID() + "\" }, \"body\": " + body + " }"));
    }

    private ResultActions issue(RequestPostProcessor auth, String contractNo) throws Exception {
        return call("/api/contract/vacct/issue", auth, "{ \"contractNo\": \"" + contractNo + "\" }");
    }

    private String issuedAccount(String contractNo) throws Exception {
        String json = issue(agent, contractNo).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.body.account.vacctNo");
    }

    /** 모의 은행 입금. 보험사 응답코드를 돌려준다 */
    private String deposit(String vacctNo, long amount, String bankTxNo) throws Exception {
        String json = call("/api/admin/vacct/sim-deposit", admin, "{ \"vacctNo\": \"" + vacctNo + "\", \"amount\": " + amount
                + ", \"depositorNm\": \"홍길동\"" + (bankTxNo == null ? "" : ", \"bankTxNo\": \"" + bankTxNo + "\"") + " }")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.body.responseCode");
    }

    /** 가상계좌 현황 응답 JSON */
    private String inquiry(String contractNo) throws Exception {
        return call("/api/contract/vacct/inquiry", operator, "{ \"contractNo\": \"" + contractNo + "\" }")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static long number(String json, String path) {
        return ((Number) JsonPath.read(json, path)).longValue();
    }

    private static String text(String json, String path) {
        return JsonPath.read(json, path);
    }

    @Test
    void 배정한_계좌로_남은_보험료까지_입금받아_수납하고_다_받으면_회수한다() throws Exception {
        String no = contract("10", "E-AG-VAC");
        String vacct = issuedAccount(no);
        assertThat(vacct).startsWith("5620");
        issue(agent, no).andExpect(jsonPath("$.body.account.vacctNo").value(vacct));   // 다시 눌러도 같은 번호

        assertThat(deposit(vacct, 100_000, null)).isEqualTo("0000");
        String after = inquiry(no);
        assertThat(number(after, "$.body.paidTotal")).isEqualTo(100_000);
        assertThat(number(after, "$.body.remaining")).isEqualTo(200_000);
        assertThat(jdbc.queryForObject("SELECT PAY_METHOD FROM TB_CTR_PAYMENT WHERE CONTRACT_NO = ?", String.class, no)).isEqualTo("VACCT");

        assertThat(deposit(vacct, 250_000, null)).isEqualTo(BankLayouts.VACCT_OVER);   // 남은 보험료 초과는 받지 않는다
        assertThat(deposit(vacct, 200_000, null)).isEqualTo("0000");
        String paid = inquiry(no);
        assertThat(number(paid, "$.body.remaining")).isZero();
        assertThat(text(paid, "$.body.account.statCd")).isEqualTo("90");
        assertThat(text(paid, "$.body.account.releaseRsn")).isEqualTo("PAID");
        assertThat(number(paid, "$.body.deposits.length()")).isEqualTo(3);
        assertThat(text(paid, "$.body.deposits[1].resultCd")).isEqualTo(BankLayouts.VACCT_OVER);   // 거절도 남는다 (최근 순)

        assertThat(deposit(vacct, 1_000, null)).isEqualTo(BankLayouts.VACCT_NO_ACCOUNT);   // 회수한 계좌
        assertThat(deposit("5620999999999999", 1_000, null)).isEqualTo(BankLayouts.VACCT_NO_ACCOUNT);   // 없는 계좌

        // 다 받았으므로 승인할 수 있다
        call("/api/contract/status-change", underwriter, "{ \"contractNo\": \"" + no + "\", \"ctrStatCd\": \"20\" }")
                .andExpect(status().isOk());
    }

    @Test
    void 같은_거래고유번호로_다시_온_통지는_처음_결과로_답하고_두_번_수납하지_않는다() throws Exception {
        String no = contract("10", "E-AG-VAC");
        String vacct = issuedAccount(no);
        String txNo = "VDTEST" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);

        assertThat(deposit(vacct, 50_000, txNo)).isEqualTo("0000");
        assertThat(deposit(vacct, 50_000, txNo)).isEqualTo("0000");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM TB_CTR_PAYMENT WHERE CONTRACT_NO = ?", Integer.class, no)).isEqualTo(1);

        String overTx = "VDOVER" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        assertThat(deposit(vacct, 999_999, overTx)).isEqualTo(BankLayouts.VACCT_OVER);
        assertThat(deposit(vacct, 999_999, overTx)).isEqualTo(BankLayouts.VACCT_OVER);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM TB_VACCT_DEPOSIT WHERE CONTRACT_NO = ?", Integer.class, no)).isEqualTo(2);

        // 수신 전문도 FEP 로그에 방향 IN 으로 남는다
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM TB_FEP_MSG_LOG WHERE DIRECTION = 'IN' AND TRACE_NO = ?", Integer.class, txNo))
                .isEqualTo(2);
    }

    @Test
    void 다른_방법으로_다_받으면_입금을_거절하고_승인하면_계좌를_회수한다() throws Exception {
        String no = contract("10", "E-AG-VAC");
        String vacct = issuedAccount(no);
        call("/api/contract/payment", operator, "{ \"contractNo\": \"" + no + "\", \"payAmt\": 300000, \"payMethod\": \"CARD\" }")
                .andExpect(status().isOk());

        assertThat(deposit(vacct, 10_000, null)).isEqualTo(BankLayouts.VACCT_NOT_APPLIED);   // 완납
        issue(agent, no).andExpect(status().isOk()).andExpect(jsonPath("$.body.account.statCd").value("10"));   // 계좌는 아직 배정 상태

        call("/api/contract/status-change", underwriter, "{ \"contractNo\": \"" + no + "\", \"ctrStatCd\": \"20\" }")
                .andExpect(status().isOk());
        String approved = inquiry(no);
        assertThat(text(approved, "$.body.account.statCd")).isEqualTo("90");
        assertThat(text(approved, "$.body.account.releaseRsn")).isEqualTo("STATUS");
        issue(agent, no).andExpect(status().isConflict()).andExpect(jsonPath("$.header.responseCode").value("E-VAC-002"));
    }

    @Test
    void 자동이체_출금이_진행_중이면_입금을_거절한다() throws Exception {
        String no = contract("10", "E-AG-VAC");
        String vacct = issuedAccount(no);
        jdbc.update("""
                INSERT INTO TB_CMS_MANDATE (CONTRACT_NO, PAYER_NM, BANK_CD, ACCOUNT_ENC, ACCOUNT_MASK, CONSENT_METHOD, CONSENT_DT, CONSENT_REF,
                                            STAT_CD, REG_DT, GLOBAL_TX_ID)
                VALUES (?, '홍길동', '004', 'x', '111*****344', 'PAPER', NOW(), 'REF', '30', NOW(), ?)""", no, "tx-m-" + no);
        long mandateId = jdbc.queryForObject("SELECT MANDATE_ID FROM TB_CMS_MANDATE WHERE CONTRACT_NO = ?", Long.class, no);
        jdbc.update("""
                INSERT INTO TB_CMS_DEBIT (DEBIT_DT, MANDATE_ID, CONTRACT_NO, AMOUNT, ATTEMPT_NO, STAT_CD, JOB_EXECUTION_ID, CREATED_DT)
                VALUES (?, ?, ?, 300000, 1, '20', 0, NOW())""", TODAY, mandateId, no);

        assertThat(deposit(vacct, 300_000, null)).isEqualTo(BankLayouts.VACCT_CMS_IN_FLIGHT);
        assertThat(number(inquiry(no), "$.body.paidTotal")).isZero();
    }

    @Test
    void 번호는_배정_전_계좌부터_쓰고_회수한_번호는_30일이_지나야_다시_배정한다() throws Exception {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        // 풀을 모두 회수 상태로 만든다: 하나만 31일 전에 회수, 나머지는 어제 회수
        jdbc.update("UPDATE TB_VACCT SET STAT_CD = '90', RELEASE_DT = ?, RELEASE_RSN = 'PAID' WHERE BANK_CD = '004' AND STAT_CD <> '10'",
                now.minusDays(1));
        String reusable = jdbc.queryForObject("SELECT MIN(VACCT_NO) FROM TB_VACCT WHERE BANK_CD = '004' AND STAT_CD = '90'", String.class);
        jdbc.update("UPDATE TB_VACCT SET RELEASE_DT = ? WHERE BANK_CD = '004' AND VACCT_NO = ?", now.minusDays(31), reusable);

        String first = contract("10", "E-AG-VAC");
        assertThat(issuedAccount(first)).isEqualTo(reusable);
        issue(agent, contract("10", "E-AG-VAC")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.header.responseCode").value("E-VAC-004"));
        call("/api/admin/vacct/deposit-list", operator, "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.body.assignableCount").value(0));
    }

    @Test
    void 배정은_청약_접수_쪽만_하고_설계사는_본인_계약만_다룬다() throws Exception {
        String no = contract("10", "E-AG-VAC");
        issue(otherAgent, no).andExpect(status().isNotFound()).andExpect(jsonPath("$.header.responseCode").value("E-CTR-010"));
        issue(underwriter, no).andExpect(status().isForbidden());
        issue(operator, contract("20", "E-AG-VAC")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.header.responseCode").value("E-VAC-002"));
        call("/api/contract/vacct/inquiry", underwriter, "{ \"contractNo\": \"" + no + "\" }")
                .andExpect(status().isOk()).andExpect(jsonPath("$.body.account").isEmpty());
        call("/api/admin/vacct/sim-deposit", operator, "{ \"vacctNo\": \"x\", \"amount\": 1, \"depositorNm\": \"a\" }")
                .andExpect(status().isForbidden());
        call("/api/admin/vacct/sim-deposit", admin, "{ \"vacctNo\": \"x\", \"amount\": 1.5, \"depositorNm\": \"a\" }")
                .andExpect(jsonPath("$.header.responseCode").value("E-VAC-007"));
    }

    @Test
    void 입금_통지_목록은_거절만_골라_볼_수_있다() throws Exception {
        String no = contract("10", "E-AG-VAC");
        String vacct = issuedAccount(no);
        deposit(vacct, 10_000, null);
        deposit(vacct, 999_999, null);

        call("/api/admin/vacct/deposit-list", operator, "{ \"resultCd\": \"REJECTED\" }").andExpect(status().isOk())
                .andExpect(jsonPath("$.body.deposits[?(@.contractNo == '" + no + "')].resultCd").value(BankLayouts.VACCT_OVER));
        call("/api/admin/vacct/deposit-list", operator, "{ \"resultCd\": \"0000\" }")
                .andExpect(jsonPath("$.body.deposits[?(@.contractNo == '" + no + "')].amount").value(10000));
        call("/api/admin/vacct/deposit-list", operator, "{ \"resultCd\": \"X\" }")
                .andExpect(jsonPath("$.header.responseCode").value("E-VAC-005"));
    }

    @Test
    void 길이가_맞지_않거나_처리기가_없는_수신_전문은_오류코드로_답한다() {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        String unknown = FepHeader.request(FepHeader.REQUEST, "V999", "004", "VDUNKNOWN0000000001", now, "");
        assertThat(responseCode(fepInbound.receive(BankLayouts.INST, unknown.getBytes(CHARSET)))).isEqualTo(FepInbound.NO_HANDLER);

        String shortMessage = FepHeader.request(FepHeader.REQUEST, BankLayouts.VACCT_DEPOSIT, "004", "VDSHORT00000000001", now, "");
        byte[] cut = (shortMessage + "X").getBytes(CHARSET);   // 공통부 길이와 실제 길이가 다르다
        assertThat(responseCode(fepInbound.receive(BankLayouts.INST, cut))).isEqualTo(FepInbound.LENGTH_ERROR);

        assertThat(responseCode(fepInbound.receive(BankLayouts.INST, shortMessage.getBytes(CHARSET)))).isEqualTo(BankLayouts.FORMAT_ERROR);
    }

    private static String responseCode(byte[] response) {
        return FepHeader.parse(new String(response, CHARSET)).get("responseCode");
    }
}
