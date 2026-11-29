package com.insur.insurcoresystem.service.vacct.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 보험료 가상계좌 API 요청 바디
 */
public final class VirtualAccountRequests {

    private VirtualAccountRequests() {
    }

    /** 계약 지정 (발급, 조회) */
    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Contract {
        /** 증권번호 */
        @Schema(description = "증권번호")
        private String contractNo;
    }

    /** 입금 통지 목록 조건 */
    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepositList {
        /** 통지 받은 날 (서울 기준, 생략하면 오늘) */
        @Schema(description = "통지 받은 날 (서울 기준, 생략하면 오늘)")
        private LocalDate recvDate;
        /** 결과 (0000: 수납, V101~V104: 거절 사유별, REJECTED: 거절 전부, 생략하면 전체) */
        @Schema(description = "결과 (0000: 수납, V101~V104: 거절 사유별, REJECTED: 거절 전부, 생략하면 전체)")
        private String resultCd;
        /** 최대 건수 (1~500, 기본 200) */
        @Schema(description = "최대 건수 (1~500, 기본 200)")
        private Integer limit;
    }

    /** 모의 은행 입금 (개발·시험용) */
    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SimulatedDeposit {
        /** 가상계좌 번호 */
        @Schema(description = "가상계좌 번호")
        private String vacctNo;
        /** 입금액 (원, 1 이상 정수) */
        @Schema(description = "입금액 (원, 1 이상 정수)")
        private BigDecimal amount;
        /** 입금자명 (20바이트까지) */
        @Schema(description = "입금자명 (20바이트까지)")
        private String depositorNm;
        /** 은행 거래고유번호 (생략하면 모의 은행이 만든다. 같은 번호로 다시 보내 재전송을 흉내 낼 때 넣는다) */
        @Schema(description = "은행 거래고유번호 (생략하면 모의 은행이 만든다. 같은 번호로 다시 보내 재전송을 흉내 낼 때 넣는다)")
        private String bankTxNo;
    }
}
