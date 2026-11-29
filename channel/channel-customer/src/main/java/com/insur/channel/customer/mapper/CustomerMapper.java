package com.insur.channel.customer.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.Builder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 본인인증 요청(TB_IDV)과 고객 계정(TB_CUST) 매퍼.
 */
@Mapper
public interface CustomerMapper {

    void insertIdv(Idv idv);

    /** 본인인증 요청을 잠그고 읽는다 */
    Optional<Idv> lockIdv(String idvId);

    int updateIdvTry(@Param("idvId") String idvId, @Param("tryCnt") int tryCnt);

    int markIdvVerified(@Param("idvId") String idvId, @Param("ci") String ci, @Param("now") LocalDateTime now);

    int markIdvUsed(@Param("idvId") String idvId, @Param("now") LocalDateTime now);

    long nextCustSeq();

    void insertCustomer(Customer customer);

    Optional<Customer> findByCustNo(String custNo);

    boolean existsLoginId(String loginId);

    boolean existsCi(String ci);

    /** 로그인할 때 계정 행을 잠그고 읽는다 (실패 횟수를 정확히 세기 위해) */
    Optional<Customer> lockByLoginId(String loginId);

    int updateLoginResult(@Param("custNo") String custNo, @Param("failCnt") int failCnt, @Param("lockUntil") LocalDateTime lockUntil,
                          @Param("lastLoginDt") LocalDateTime lastLoginDt, @Param("now") LocalDateTime now);

    @Builder
    record Idv(String idvId, String custNm, LocalDate birthDate, String phoneMask, String phoneHash, String codeHash,
               LocalDateTime expiresAt, int tryCnt, LocalDateTime verifiedDt, String ci, LocalDateTime usedDt, LocalDateTime regDt) {
    }

    @Builder
    record Customer(String custNo, String loginId, String pwdHash, String custNm, LocalDate birthDate, String phoneMask, String ci,
                    String statCd, int failCnt, LocalDateTime lockUntil, LocalDateTime lastLoginDt, LocalDateTime regDt,
                    LocalDateTime updDt) {
    }
}
