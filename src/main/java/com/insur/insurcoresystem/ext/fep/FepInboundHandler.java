package com.insur.insurcoresystem.ext.fep;

import java.util.Map;

/**
 * 기관이 보내 오는 업무 요청 전문(수신) 처리기. {@link FepInbound} 가 기관 코드와 거래 구분으로 찾아 부른다.
 * 처리기는 자기 트랜잭션을 끝내고(커밋) 응답코드를 돌려준다. 응답을 보내기 전에 커밋해야 "응답했는데 기록은 없는" 상태가 생기지 않는다.
 */
public interface FepInboundHandler {

    /** 기관 코드 (TB_FEP_INST) */
    String instCd();

    /** 거래 구분 (예: V100) */
    String txType();

    /**
     * @param header  공통부
     * @param message 전문 전체 (공통부 포함)
     * @return 응답코드와 응답 개별부
     */
    Reply handle(Map<String, String> header, String message);

    /** 응답코드와 응답 개별부 (없으면 빈 문자열) */
    record Reply(String code, String body) {

        public static Reply of(String code) {
            return new Reply(code, "");
        }
    }
}
