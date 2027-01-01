package com.insur.channel.customer;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 본인인증 설정 (app.idv.*)
 *
 * @param mode     simulator 만 있다 (모의 본인인증: 문자를 보내지 않고 응답에 인증번호를 담아 준다). 다른 값이면 기동하지 않는다
 * @param ciSecret 연계정보·휴대폰 해시용 비밀값 (IDV_CI_SECRET, 32자 이상)
 */
@ConfigurationProperties(prefix = "app.idv")
public record IdentityVerificationProperties(String mode, String ciSecret) {

    public IdentityVerificationProperties {
        mode = mode == null ? "simulator" : mode;
        if (!"simulator".equals(mode)) {
            throw new IllegalStateException("app.idv.mode 는 simulator 만 지원한다 (실제 본인인증 기관 연동은 아직 없다): " + mode);
        }
        if (ciSecret == null || ciSecret.length() < 32) {
            throw new IllegalStateException("app.idv.ci-secret(IDV_CI_SECRET) 은 32자 이상이어야 한다.");
        }
    }
}
