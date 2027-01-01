package com.insur.channel.policy.mapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;

/**
 * 고객과 기간계 계약의 연결 (TB_CUST_CONTRACT). 기간계는 채널 단위로만 범위를 나누므로 고객별 범위는 이 표로 지킨다.
 */
@Mapper
public interface CustContractMapper {

    /** entryPath: WEB 홈페이지, APP 모바일 앱 ({@link com.insur.channel.policy.EntryPath}) */
    record CustContract(String contractNo, String custNo, String applNo, String prdCd, String globalTxId,
                        LocalDateTime explainedDt, LocalDateTime regDt, String entryPath) {
    }

    void insert(CustContract row);

    Optional<CustContract> findByGlobalTxId(String globalTxId);

    Optional<CustContract> findByContractNo(String contractNo);

    /** 고객의 계약 (최근 가입 순, 최대 limit 건) */
    List<CustContract> findByCustNo(String custNo, int limit);
}
