package com.insur.channel.mobile.mapper;

import java.time.LocalDateTime;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;

/**
 * 앱 리프레시 토큰 (TB_MOB_REFRESH_TOKEN). 원문은 두지 않고 SHA-256 만 둔다.
 */
@Mapper
public interface RefreshTokenMapper {

    record RefreshToken(Long tokenId, String familyId, String custNo, String tokenHash, String deviceNm, LocalDateTime issuedDt,
                        LocalDateTime expiresDt, LocalDateTime familyExpiresDt, LocalDateTime usedDt, LocalDateTime revokedDt,
                        String revokeRsn) {
    }

    void insert(RefreshToken row);

    /** 해시로 찾고 행을 잠근다 (같은 토큰으로 동시에 두 번 바꾸지 못하게) */
    Optional<RefreshToken> findForUpdateByHash(String tokenHash);

    int markUsed(long tokenId, LocalDateTime usedDt);

    /** 묶음에서 아직 끊지 않은 토큰을 모두 끊는다 */
    int revokeFamily(String familyId, String revokeRsn, LocalDateTime revokedDt);
}
