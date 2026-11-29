package com.insur.channel.common;

/**
 * 오류 응답 본문 (고객 화면 API 공통)
 *
 * @param code    오류 코드 (E-CUS-001 처럼 업무별 접두사, 기간계 오류는 기간계 코드 그대로)
 * @param message 고객에게 보여 줄 문장
 */
public record ErrorBody(String code, String message) {
}
