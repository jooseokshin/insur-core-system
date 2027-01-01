package com.insur.insurcoresystem.vacct.mapper;

import com.insur.insurcoresystem.vacct.dto.VirtualAccountResponses;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 보험료 가상계좌 풀(TB_VACCT)과 입금 통지(TB_VACCT_DEPOSIT) 매퍼.
 */
@Mapper
public interface VirtualAccountMapper {

    // ---- 풀·배정 ----

    /** 계약에 배정된(10) 계좌 */
    Optional<Vacct> findActiveByContract(String contractNo);

    /** 계약에 마지막으로 배정했던 계좌 (회수한 것 포함) */
    Optional<Vacct> findLatestByContract(String contractNo);

    /**
     * 배정할 수 있는 계좌 하나를 잠그고 가져온다: 배정 전(00), 또는 회수(90)한 지 reuseBefore 이전인 계좌 (번호 순, FOR UPDATE SKIP LOCKED).
     */
    Optional<Vacct> lockAssignable(@Param("bankCd") String bankCd, @Param("reuseBefore") LocalDateTime reuseBefore);

    /** 배정할 수 있는 계좌 수 */
    long countAssignable(@Param("bankCd") String bankCd, @Param("reuseBefore") LocalDateTime reuseBefore);

    int assign(@Param("bankCd") String bankCd, @Param("vacctNo") String vacctNo, @Param("contractNo") String contractNo,
               @Param("now") LocalDateTime now, @Param("empId") String empId);

    Optional<Vacct> find(@Param("bankCd") String bankCd, @Param("vacctNo") String vacctNo);

    /** 계좌 행을 잠그고 읽는다 */
    Optional<Vacct> lock(@Param("bankCd") String bankCd, @Param("vacctNo") String vacctNo);

    /** 계약에 배정된 계좌를 회수(90)한다. 배정된 것이 없으면 0 */
    int releaseActive(@Param("contractNo") String contractNo, @Param("now") LocalDateTime now, @Param("reason") String reason);

    // ---- 입금 통지 ----

    Optional<VirtualAccountResponses.Deposit> findDepositByTx(@Param("bankCd") String bankCd, @Param("bankTxNo") String bankTxNo);

    /** 통지를 남긴다. 같은 (은행, 거래고유번호)가 이미 있으면 아무것도 하지 않고 0 */
    int insertDeposit(NewDeposit deposit);

    /** 계약의 최근 입금 통지 20건 (거절 포함) */
    List<VirtualAccountResponses.Deposit> findDepositsByContract(String contractNo);

    /** [from, to) 에 받은 통지 (최근 순). resultCd 가 null 이면 전체, 'REJECTED' 면 거절만 */
    List<VirtualAccountResponses.Deposit> findDeposits(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                                       @Param("resultCd") String resultCd, @Param("limit") int limit);

    /**
     * 가상계좌. statCd: 00 배정 전, 10 배정, 90 회수
     */
    record Vacct(String bankCd, String vacctNo, String statCd, String contractNo, LocalDateTime assignDt, String assignEmpId,
                 LocalDateTime releaseDt, String releaseRsn) {
    }

    @Builder
    record NewDeposit(String bankCd, String bankTxNo, String vacctNo, String contractNo, String depositorNm, BigDecimal amount,
                      LocalDateTime depositDt, LocalDateTime recvDt, String resultCd, String resultMsg, Long paymentId) {
    }
}
