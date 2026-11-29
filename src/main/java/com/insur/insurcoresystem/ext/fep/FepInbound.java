package com.insur.insurcoresystem.ext.fep;

import static com.insur.insurcoresystem.ext.FixedLengthCodec.CHARSET;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * FEP 수신: 기관이 보내 오는 요청 전문(예: 은행 가상계좌 입금 통지)을 받아 처리기에 넘기고 응답 전문을 만든다.
 * 보내는 쪽({@link FepGateway})과 같은 공통부를 쓰고, 모든 수신을 {@link FepMessageLogger} 로 방향 IN 으로 남긴다.
 * <ul>
 *     <li>전문 길이가 공통부와 다르면 E001, 처리기가 없는 거래면 E002 로 답한다.</li>
 *     <li>망관리 요청(0800)은 처리기 없이 정상으로 답한다 (기관 쪽 회선 확인).</li>
 *     <li>처리기가 예상하지 못한 오류를 내면 9999 로 답한다. 기관은 같은 거래고유번호로 다시 보내므로, 처리기는 재전송을 가려내야 한다.</li>
 * </ul>
 * 실제 운영에서는 기관 전용선(TCP)으로 받는다. 여기서는 모의 기관이 이 클래스를 직접 부른다.
 */
@Slf4j
@Component
public class FepInbound {

    public static final String LENGTH_ERROR = "E001";
    public static final String NO_HANDLER = "E002";
    public static final String SYSTEM_ERROR = "9999";

    private final Map<String, FepInboundHandler> handlers;
    private final FepMessageLogger messageLogger;
    private final Clock clock;

    public FepInbound(List<FepInboundHandler> handlers, FepMessageLogger messageLogger, Clock clock) {
        this.handlers = handlers.stream().collect(Collectors.toMap(h -> key(h.instCd(), h.txType()), Function.identity()));
        this.messageLogger = messageLogger;
        this.clock = clock;
    }

    private static String key(String instCd, String txType) {
        return instCd + "|" + txType;
    }

    /**
     * 수신 전문을 처리하고 응답 전문을 돌려준다.
     *
     * @param instCd 보내 온 기관 (전용선마다 기관이 정해져 있다)
     * @throws IllegalArgumentException 공통부를 해석할 수 없는 전문 (응답할 수 없다)
     */
    public byte[] receive(String instCd, byte[] request) {
        LocalDateTime reqDt = LocalDateTime.now(clock);
        long started = System.nanoTime();
        String message = new String(request, CHARSET);
        Map<String, String> header;
        try {
            header = FepHeader.parse(message);
        } catch (RuntimeException e) {
            messageLogger.log("IN", instCd, "????", "-", reqDt, 0, "ERROR", null, request, null, "공통부 해석 실패");
            throw new IllegalArgumentException("공통부를 해석할 수 없는 전문입니다.", e);
        }
        String txType = header.get("txType");
        String traceNo = header.get("traceNo");

        FepInboundHandler.Reply reply;
        String error = null;
        if (Integer.parseInt(header.get("length")) != request.length) {
            reply = FepInboundHandler.Reply.of(LENGTH_ERROR);
        } else if (FepHeader.NETWORK_REQUEST.equals(header.get("kind"))) {
            reply = FepInboundHandler.Reply.of(FepHeader.OK);
        } else if (!FepHeader.REQUEST.equals(header.get("kind")) || !handlers.containsKey(key(instCd, txType))) {
            reply = FepInboundHandler.Reply.of(NO_HANDLER);
        } else {
            try {
                reply = handlers.get(key(instCd, txType)).handle(header, message);
            } catch (RuntimeException e) {
                log.error("FEP 수신 처리 오류: 기관={}, 거래={}, 추적번호={}", instCd, txType, traceNo, e);
                reply = FepInboundHandler.Reply.of(SYSTEM_ERROR);
                error = e.getClass().getSimpleName() + ": " + e.getMessage();
            }
        }
        byte[] response = FepHeader.respond(header, reply.code(), reply.body(), LocalDateTime.now(clock));
        long elapsed = (System.nanoTime() - started) / 1_000_000;
        messageLogger.log("IN", instCd, txType, traceNo, reqDt, elapsed, FepHeader.OK.equals(reply.code()) ? "OK" : "ERROR",
                reply.code(), request, response.length, error);
        return response;
    }
}
