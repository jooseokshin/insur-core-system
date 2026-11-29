package com.insur.insurcoresystem.controller;

import static com.insur.insurcoresystem.common.web.CommonMessages.requireBody;
import static com.insur.insurcoresystem.common.web.CommonMessages.success;

import com.insur.insurcoresystem.common.dto.CommonMessage;
import com.insur.insurcoresystem.common.exception.BusinessException;
import com.insur.insurcoresystem.ext.FixedLengthCodec;
import com.insur.insurcoresystem.ext.bank.BankLayouts;
import com.insur.insurcoresystem.ext.bank.BankSimulator;
import com.insur.insurcoresystem.service.vacct.VirtualAccountService;
import com.insur.insurcoresystem.service.vacct.dto.VirtualAccountRequests;
import com.insur.insurcoresystem.service.vacct.dto.VirtualAccountResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 가상계좌 입금 운영: 입금 통지 목록과 개발용 모의 입금
 */
@Tag(name = "가상계좌 운영", description = "은행 입금 통지 목록과 번호 풀 상태, 개발용 모의 은행 입금")
@RestController
@RequestMapping("/api/admin/vacct")
@RequiredArgsConstructor
public class VirtualAccountAdminController {

    /** 전문의 금액 칸(13자리) 최대값 */
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999999");

    private final VirtualAccountService virtualAccountService;
    private final ObjectProvider<BankSimulator> bankSimulator;
    private final Clock clock;

    /**
     * 하루 입금 통지를 조회한다. (POST /api/admin/vacct/deposit-list, OPERATOR/ADMIN)
     *
     * @throws BusinessException 결과 조건 오류(E-VAC-005)
     */
    @Operation(summary = "가상계좌 입금 통지를 조회한다", description = "받은 날(서울 기준, 생략하면 오늘)의 통지를 최근 순으로. 거절한 통지도 남아 있어 고객 문의(입금이 안 된다)에 답할 수 있다. 배정할 수 있는 번호 수도 함께 준다.\n\n오류: 결과 조건 오류(E-VAC-005)")
    @PostMapping("/deposit-list")
    public CommonMessage<VirtualAccountResponses.DepositDay> depositList(@RequestBody CommonMessage<VirtualAccountRequests.DepositList> request) {
        VirtualAccountRequests.DepositList cond = request.getBody() == null ? new VirtualAccountRequests.DepositList() : request.getBody();
        LocalDate day = cond.getRecvDate() == null ? LocalDate.now(clock) : cond.getRecvDate();
        return success(request.getHeader(), new VirtualAccountResponses.DepositDay(day, virtualAccountService.assignableCount(),
                virtualAccountService.deposits(day, cond.getResultCd(), cond.getLimit())));
    }

    /**
     * 모의 은행에 고객 입금을 일으킨다 (개발·시험용). (POST /api/admin/vacct/sim-deposit, ADMIN)
     *
     * @throws BusinessException 모의 은행이 없음(E-VAC-006, 404), 입력 오류(E-VAC-007)
     */
    @Operation(summary = "모의 은행 가상계좌 입금 (개발용)", description = "모의 은행이 입금 통지(V100)를 보험사 FEP 로 보내고 응답코드를 돌려준다. 은행 거래고유번호를 같은 값으로 다시 보내면 재전송을 흉내 낸다. app.ext.bank.mode=simulator 일 때만 있다.\n\n오류: 모의 은행이 없음(E-VAC-006, 404), 입력 오류(E-VAC-007)")
    @PostMapping("/sim-deposit")
    public CommonMessage<VirtualAccountResponses.SimulatedDepositResult> simulatedDeposit(
            @RequestBody CommonMessage<VirtualAccountRequests.SimulatedDeposit> request) {
        BankSimulator bank = bankSimulator.getIfAvailable();
        if (bank == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "E-VAC-006", "모의 은행을 쓰지 않는 환경입니다.");
        }
        VirtualAccountRequests.SimulatedDeposit body = requireBody(request);
        String depositor = StringUtils.hasText(body.getDepositorNm()) ? body.getDepositorNm().trim() : "";
        BigDecimal amount = body.getAmount();
        if (!StringUtils.hasText(body.getVacctNo()) || amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 0
                || amount.compareTo(MAX_AMOUNT) > 0 || depositor.isEmpty() || FixedLengthCodec.byteLength(depositor) > 20
                || body.getBankTxNo() != null && (body.getBankTxNo().isBlank() || body.getBankTxNo().length() > 20)) {
            throw new BusinessException("E-VAC-007", "가상계좌 번호, 입금액(1원 이상 정수, 13자리 이하), 입금자명(20바이트 이하)을 넣어야 합니다.");
        }
        BankSimulator.DepositNoticeResult result = bank.notifyDeposit(VirtualAccountService.BANK_CD, body.getVacctNo().trim(),
                amount.longValueExact(), depositor, body.getBankTxNo());
        return success(request.getHeader(), new VirtualAccountResponses.SimulatedDepositResult(result.bankTxNo(), result.responseCode(),
                BankLayouts.describe(result.responseCode())));
    }
}
