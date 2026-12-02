package com.insur.channel.coreclient;

import com.insur.channel.common.ChannelException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 시험용 기간계 (channel-core-client 의 testFixtures: 웹 앱·모바일 앱 시험이 같이 쓴다). 상품 두 개(여행 TRV-T, 실손 MED-T), 보험료 = 가입금액 × 0.001 × 일수 ÷ 365 (반올림),
 * 청약은 같은 거래 ID 면 처음 결과를 돌려준다 (기간계와 같은 멱등).
 */
public class FakeCoreApi implements CoreApi {

    public final List<QuoteRequest> quotes = new ArrayList<>();
    public final Map<String, ApplyRequest> applies = new ConcurrentHashMap<>();
    public final Map<String, Contract> contracts = new ConcurrentHashMap<>();
    public final Map<String, String> byTx = new ConcurrentHashMap<>();
    public final AtomicInteger seq = new AtomicInteger();
    public volatile boolean down;

    public static final Product TRAVEL = new Product("TRV-T", "시험 여행", "04", "시험용", LocalDate.of(2026, 1, 1), null, 1, 90, true, List.of(
            new ProductCoverage("TR001", "해외상해의료비", "MAIN", true, new BigDecimal("10000000"), new BigDecimal("100000000"), BigDecimal.ZERO),
            new ProductCoverage("TR003", "휴대품손해", "RIDER", false, new BigDecimal("200000"), new BigDecimal("2000000"), new BigDecimal("10000"))));
    public static final Product MEDICAL = new Product("MED-T", "시험 실손", "05", "시험용", LocalDate.of(2026, 1, 1), null, null, null, true, List.of(
            new ProductCoverage("ME001", "급여", "MAIN", true, new BigDecimal("50000000"), new BigDecimal("50000000"), BigDecimal.ZERO)));

    public void reset() {
        quotes.clear();
        applies.clear();
        contracts.clear();
        byTx.clear();
        down = false;
    }

    @Override
    public List<Product> products(String insrClsCd, boolean onSaleOnly) {
        check();
        return List.of(TRAVEL, MEDICAL);
    }

    @Override
    public synchronized Quote quote(QuoteRequest r) {
        check();
        quotes.add(r);
        long days = ChronoUnit.DAYS.between(r.startDate(), r.endDate());
        List<QuoteCoverage> lines = r.coverages().stream().map(c -> new QuoteCoverage(c.cvrgCd(), c.cvrgCd(), c.isrdAmt(),
                new BigDecimal("0.001"), c.isrdAmt().multiply(new BigDecimal("0.001")).multiply(BigDecimal.valueOf(days))
                .divide(BigDecimal.valueOf(365), 0, RoundingMode.HALF_UP))).toList();
        return new Quote(r.insrClsCd(), days, List.of(), BigDecimal.ONE, lines,
                lines.stream().map(QuoteCoverage::prem).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @Override
    public synchronized Applied apply(String globalTxId, ApplyRequest r) {
        check();
        String no = byTx.get(globalTxId);
        if (no == null) {
            no = "POL-T-" + seq.incrementAndGet();
            byTx.put(globalTxId, no);
            applies.put(no, r);
            contracts.put(no, new Contract(no, "APP-" + no, r.insrClsCd(), r.prdCd(), r.prdCd(), "10", r.startDate(), r.endDate(),
                    r.policyholderId(), r.insuredId(), r.totalPremium(), null, null, List.of()));
        }
        Contract c = contracts.get(no);
        return new Applied(c.contractNo(), c.applNo(), c.ctrStatCd(), c.totalPremium());
    }

    @Override
    public Contract contract(String contractNo) {
        check();
        Contract c = contracts.get(contractNo);
        if (c == null) {
            throw new ChannelException(org.springframework.http.HttpStatus.NOT_FOUND, "E-CTR-010", "없음");
        }
        return c;
    }

    @Override
    public VirtualAccount issueVirtualAccount(String contractNo) {
        Contract c = contract(contractNo);
        return new VirtualAccount(contractNo, "10", c.totalPremium(), BigDecimal.ZERO, c.totalPremium(),
                new Account("004", "56200000000099", "10", null, null, null));
    }

    @Override
    public VirtualAccount virtualAccount(String contractNo) {
        return issueVirtualAccount(contractNo);
    }

    private void check() {
        if (down) {
            throw com.insur.channel.coreclient.CoreApiException.unavailable("시험: 기간계 중단");
        }
    }
}
