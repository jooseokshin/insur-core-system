package com.insur.channel.mcp.mapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 채널 기능 스위치(TB_CHN_SWITCH)와 MCP 호출 기록(TB_MCP_CALL_LOG).
 */
@Mapper
public interface McpMapper {

    record Switch(String switchCd, boolean enabledYn, String reason, LocalDateTime updDt, String updBy) {
    }

    record CallLog(Long logId, String toolNm, String argsSummary, String resultCd, String errorCd, int elapsedMs,
                   String clientAddr, LocalDateTime callDt) {
    }

    Optional<Switch> findSwitch(String switchCd);

    int updateSwitch(@Param("switchCd") String switchCd, @Param("enabled") boolean enabled, @Param("reason") String reason,
                     @Param("now") LocalDateTime now, @Param("by") String by);

    void insertCallLog(CallLog log);

    /** 최근 호출 기록 (운영 확인용) */
    List<CallLog> recentCallLogs(int limit);
}
