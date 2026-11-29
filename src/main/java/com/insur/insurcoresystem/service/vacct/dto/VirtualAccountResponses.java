package com.insur.insurcoresystem.service.vacct.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 보험료 가상계좌 API 응답
 */
public final class VirtualAccountResponses {

    private VirtualAccountResponses() {
    }

    /**
     * 계약의 가상계좌 현황
     *
     * @param account   배정된 계좌, 없으면 마지막으로 배정했던 계좌 (한 번도 없었으면 null)
     * @param paidTotal 지금까지 납입한 금액 (방법 무관)
     * @param remaining 남은 보험료
     * @param deposits  최근 입금 통지 20건 (거절 포함)
     */
    public record Inquiry(
            @Schema(description = "증권번호") String contractNo,
            @Schema(description = "계약상태코드") String ctrStatCd,
            @Schema(description = "총보험료 (원)") BigDecimal totalPremium,
            @Schema(description = "지금까지 납입한 금액 (원, 납부 방법 무관)") BigDecimal paidTotal,
            @Schema(description = "남은 보험료 (원). 가상계좌는 이 금액까지만 입금을 받는다") BigDecimal remaining,
            @Schema(description = "배정된 가상계좌. 없으면 마지막으로 배정했던 계좌 (한 번도 없었으면 null)") Account account,
            @Schema(description = "최근 입금 통지 20건 (거절 포함, 최근 순)") List<Deposit> deposits) {
    }

    /** 가상계좌 */
    public record Account(
            @Schema(description = "은행 코드") String bankCd,
            @Schema(description = "가상계좌 번호 (고객에게 안내하는 입금 계좌)") String vacctNo,
            @Schema(description = "상태 (10: 배정 - 입금 받음, 90: 회수 - 입금 거절)") String statCd,
            @Schema(description = "배정 일시") LocalDateTime assignDt,
            @Schema(description = "회수 일시") LocalDateTime releaseDt,
            @Schema(description = "회수 사유 (PAID: 보험료를 다 받음, STATUS: 승인·청약취소로 청약 상태를 벗어남)") String releaseRsn) {
    }

    /** 입금 통지 한 건 */
    public record Deposit(
            @Schema(description = "입금 통지 일련번호") long depositId,
            @Schema(description = "은행 코드") String bankCd,
            @Schema(description = "은행 거래고유번호") String bankTxNo,
            @Schema(description = "입금된 가상계좌 번호") String vacctNo,
            @Schema(description = "그때 계좌가 배정된 계약 (없는·회수한 계좌면 null)") String contractNo,
            @Schema(description = "입금자명") String depositorNm,
            @Schema(description = "입금액 (원)") BigDecimal amount,
            @Schema(description = "은행 입금 일시") LocalDateTime depositDt,
            @Schema(description = "통지 받은 일시") LocalDateTime recvDt,
            @Schema(description = "우리 응답코드 (0000: 수납, V101: 받을 수 없는 계좌, V102: 남은 보험료 초과, V103: 청약이 아니거나 완납, V104: 자동이체 출금 진행 중)")
            String resultCd,
            @Schema(description = "결과 설명") String resultMsg,
            @Schema(description = "수납 기록 번호 (납부 방법 VACCT, 거절이면 null)") Long paymentId) {
    }

    /** 하루 입금 통지와 번호 풀 상태 (운영 화면) */
    public record DepositDay(
            @Schema(description = "통지 받은 날") java.time.LocalDate recvDate,
            @Schema(description = "지금 배정할 수 있는 가상계좌 번호 수 (바닥나기 전에 은행에서 더 받아야 한다)") long assignableCount,
            @Schema(description = "입금 통지 (최근 순, 거절 포함)") List<Deposit> deposits) {
    }

    /** 모의 은행 입금 결과 (은행 쪽에서 본 결과) */
    public record SimulatedDepositResult(
            @Schema(description = "은행 거래고유번호") String bankTxNo,
            @Schema(description = "보험사 응답코드 (0000 이면 은행이 입금을 받고, 아니면 고객에게 입금 불가를 알린다)") String responseCode,
            @Schema(description = "응답코드 설명") String description) {
    }
}
