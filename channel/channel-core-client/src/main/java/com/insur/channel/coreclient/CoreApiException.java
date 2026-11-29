package com.insur.channel.coreclient;

import com.insur.channel.common.ChannelException;
import org.springframework.http.HttpStatus;

/**
 * 기간계가 오류로 답했거나 부를 수 없었다. 기간계 응답코드(E-PRM-005 등)와 문장을 그대로 담는다.
 * 기간계 장애(연결 실패·5xx)는 E-CHN-503 으로 바꾼다.
 */
public class CoreApiException extends ChannelException {

    public CoreApiException(HttpStatus status, String code, String message) {
        super(status, code, message);
    }

    public static CoreApiException unavailable(String detail) {
        return new CoreApiException(HttpStatus.SERVICE_UNAVAILABLE, "E-CHN-503",
                "보험사 시스템에 잠시 연결할 수 없습니다. 잠시 후 다시 시도해 주세요." + (detail == null ? "" : " (" + detail + ")"));
    }
}
