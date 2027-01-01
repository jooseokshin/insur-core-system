package com.insur.channel.common;

import org.springframework.http.HttpStatus;

/**
 * 채널계 업무 오류. 코드(예: E-CUS-001)와 고객에게 보여 줄 문장, HTTP 상태를 가진다.
 */
public class ChannelException extends RuntimeException {

    private final String code;
    private final HttpStatus status;

    public ChannelException(String code, String message) {
        this(HttpStatus.BAD_REQUEST, code, message);
    }

    public ChannelException(HttpStatus status, String code, String message) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
