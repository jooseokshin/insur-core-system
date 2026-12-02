package com.insur.channel.policy;

/**
 * 가입 경로. 웹과 앱은 같은 다이렉트 채널(기간계 판매채널 20, 클라이언트 ch-direct)로 청약하므로 기간계에서는 구분되지 않고,
 * 채널계 TB_CUST_CONTRACT.ENTRY_PATH 에만 남긴다. 실행 앱이 {@code app.channel.entry-path} 로 정한다 ({@link PolicyConfig})
 * (channel-app = WEB, channel-mobile-app = APP).
 */
public enum EntryPath {
    /** 다이렉트 홈페이지 */
    WEB,
    /** 모바일 앱 */
    APP
}
