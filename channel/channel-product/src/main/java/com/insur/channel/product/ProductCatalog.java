package com.insur.channel.product;

import com.insur.channel.common.ChannelException;
import com.insur.channel.coreclient.CoreApi;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * 판매 중인 상품 목록. 상품은 기간계가 마이그레이션으로만 바꾸므로 60초 동안 기억해 두고 다시 묻지 않는다
 * (MCP 도구·화면이 자주 부른다). 기간계가 안 되면 기억해 둔 목록을 그대로 쓴다.
 */
@Service
public class ProductCatalog {

    static final Duration TTL = Duration.ofSeconds(60);

    private final CoreApi core;
    private final Clock clock;
    private volatile Cached cached;

    private record Cached(List<CoreApi.Product> products, Instant at) {
    }

    public ProductCatalog(CoreApi core, Clock clock) {
        this.core = core;
        this.clock = clock;
    }

    /** 판매 중인 상품 (보험종목 순) */
    public List<CoreApi.Product> onSale() {
        Cached c = cached;
        Instant now = clock.instant();
        if (c != null && now.isBefore(c.at().plus(TTL))) {
            return c.products();
        }
        try {
            List<CoreApi.Product> list = core.products(null, true).stream()
                    .filter(CoreApi.Product::onSale)
                    .sorted((a, b) -> (a.insrClsCd() + a.prdCd()).compareTo(b.insrClsCd() + b.prdCd()))
                    .toList();
            cached = new Cached(list, now);
            return list;
        } catch (ChannelException e) {
            if (c != null) {
                return c.products();
            }
            throw e;
        }
    }

    public Optional<CoreApi.Product> find(String prdCd) {
        return onSale().stream().filter(p -> p.prdCd().equals(prdCd)).findFirst();
    }

    /** 판매 중인 상품을 찾는다. 없거나 판매가 끝났으면 E-QTE-001 (404) */
    public CoreApi.Product require(String prdCd) {
        return find(prdCd == null ? "" : prdCd)
                .orElseThrow(() -> new ChannelException(HttpStatus.NOT_FOUND, "E-QTE-001", "판매 중인 상품이 아닙니다: " + prdCd));
    }

    /** 시험용: 기억해 둔 목록을 지운다 */
    public void evict() {
        cached = null;
    }
}
