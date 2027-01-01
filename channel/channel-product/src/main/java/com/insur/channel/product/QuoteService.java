package com.insur.channel.product;

import com.insur.channel.common.ChannelException;
import com.insur.channel.coreclient.CoreApi;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 보험료 견적. 판매 중인 상품만, 담보를 고르지 않으면 필수 담보를 최소 가입금액으로 넣는다.
 * 계산은 기간계가 한다 (채널계는 요율을 갖지 않는다). 다이렉트 할인은 기간계가 채널 토큰으로 넣는다.
 */
@Service
public class QuoteService {

    /** 보험 시작일은 내일부터 90일 안 */
    public static final int MAX_START_DAYS = 90;

    private final CoreApi core;
    private final ProductCatalog catalog;
    private final Clock clock;

    public QuoteService(CoreApi core, ProductCatalog catalog, Clock clock) {
        this.core = core;
        this.catalog = catalog;
        this.clock = clock;
    }

    /** 견적 입력. endDate·coverages 는 비워도 된다 */
    public record QuoteInput(String prdCd, LocalDate startDate, LocalDate endDate, CoreApi.Rating rating,
                             List<CoreApi.CoverageAmount> coverages) {
    }

    /** 견적 결과. request 는 실제로 기간계에 보낸 값 (청약에 그대로 쓴다) */
    public record QuoteResult(CoreApi.Product product, CoreApi.QuoteRequest request, CoreApi.Quote quote) {
    }

    public QuoteResult quote(QuoteInput in) {
        CoreApi.QuoteRequest req = toRequest(in);
        return new QuoteResult(catalog.require(in.prdCd()), req, core.quote(req));
    }

    /**
     * 입력을 기간계 견적 요청으로 바꾼다.
     *
     * @throws ChannelException 시작일(E-QTE-002), 담보(E-QTE-003)
     */
    public CoreApi.QuoteRequest toRequest(QuoteInput in) {
        CoreApi.Product p = catalog.require(in.prdCd());
        LocalDate today = LocalDate.now(clock);
        LocalDate start = in.startDate() == null ? today.plusDays(1) : in.startDate();
        if (!start.isAfter(today) || start.isAfter(today.plusDays(MAX_START_DAYS))) {
            throw new ChannelException("E-QTE-002", "보험 시작일은 내일부터 " + MAX_START_DAYS + "일 안에서 골라 주세요.");
        }
        LocalDate end = in.endDate() != null ? in.endDate() : defaultEnd(p, start);
        if (!end.isAfter(start)) {
            throw new ChannelException("E-QTE-002", "보험 종료일은 시작일 뒤여야 합니다.");
        }
        Map<String, CoreApi.ProductCoverage> byCode = p.coverages().stream()
                .collect(Collectors.toMap(CoreApi.ProductCoverage::cvrgCd, Function.identity()));
        List<CoreApi.CoverageAmount> chosen = new ArrayList<>();
        if (in.coverages() == null || in.coverages().isEmpty()) {
            for (CoreApi.ProductCoverage c : p.coverages()) {
                if (c.required()) {
                    chosen.add(new CoreApi.CoverageAmount(c.cvrgCd(), c.minIsrdAmt()));
                }
            }
        } else {
            for (CoreApi.CoverageAmount c : in.coverages()) {
                CoreApi.ProductCoverage pc = byCode.get(c.cvrgCd());
                if (pc == null) {
                    throw new ChannelException("E-QTE-003", "이 상품에 없는 담보입니다: " + c.cvrgCd());
                }
                if (chosen.stream().anyMatch(x -> x.cvrgCd().equals(c.cvrgCd()))) {
                    throw new ChannelException("E-QTE-003", "담보를 두 번 넣었습니다: " + c.cvrgCd());
                }
                BigDecimal amt = c.isrdAmt() == null ? pc.minIsrdAmt() : c.isrdAmt();
                chosen.add(new CoreApi.CoverageAmount(c.cvrgCd(), amt));
            }
            // 필수 담보를 빠뜨렸으면 최소 금액으로 넣는다 (기간계는 빠지면 거절한다)
            for (CoreApi.ProductCoverage pc : p.coverages()) {
                if (pc.required() && chosen.stream().noneMatch(x -> x.cvrgCd().equals(pc.cvrgCd()))) {
                    chosen.add(new CoreApi.CoverageAmount(pc.cvrgCd(), pc.minIsrdAmt()));
                }
            }
        }
        return new CoreApi.QuoteRequest(p.insrClsCd(), p.prdCd(), start, end, in.rating(), chosen);
    }

    /** 기간이 짧은 상품(최대 90일 이하)은 7일, 그 밖은 1년 */
    static LocalDate defaultEnd(CoreApi.Product p, LocalDate start) {
        if (p.maxTermDays() != null && p.maxTermDays() <= 90) {
            return start.plusDays(Math.min(7, p.maxTermDays()));
        }
        return start.plusYears(1);
    }
}
