package com.insur.channel.mcp.mobile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * MCP 도구가 부르는 모바일 앱 서버(channel-mobile-app) 공개 API. 로그인 없이 쓰는 상품 안내와 견적뿐이다.
 * MCP 는 기간계도, 채널계의 상품·견적 모듈도 직접 부르지 않고 이 통로 하나로만 데이터를 얻는다.
 * 레코드는 모바일 서버 JSON 에서 MCP 가 쓰는 칸만 받는다 (나머지 칸은 무시한다).
 */
public interface MobileApi {

    /** GET /api/products: 판매 중인 상품 */
    List<ProductView> products();

    /** GET /api/products/{prdCd}: 없거나 판매가 끝나면 404 E-QTE-001 */
    ProductView product(String prdCd);

    /** POST /api/quote: 견적 (계산은 기간계가 한다) */
    QuoteResult quote(QuoteInput input);

    // ---- 모바일 서버 응답 모양 ----

    record ProductView(Product product, String className, List<Field> ratingFields, boolean creditInfoConsentRequired) {
    }

    record Product(String prdCd, String prdNm, String insrClsCd, String prdDesc, LocalDate saleTo, Integer minTermDays,
                   Integer maxTermDays, List<Coverage> coverages) {
    }

    record Coverage(String cvrgCd, String cvrgNm, String cvrgType, boolean required, BigDecimal minIsrdAmt, BigDecimal maxIsrdAmt,
                    BigDecimal deductibleAmt) {
    }

    /** 견적 입력 항목 (derivedFromBirth: 로그인한 고객이면 생년월일로 채우는 나이 칸) */
    record Field(String key, String label, String type, List<Option> options, Integer min, Integer max, boolean derivedFromBirth) {
    }

    record Option(String code, String name) {
    }

    record Rating(Integer driverAge, String discountGrade, String structureGrade, String travelRegion, Integer insuredAge) {
    }

    record CoverageAmount(String cvrgCd, BigDecimal isrdAmt) {
    }

    record QuoteInput(String prdCd, LocalDate startDate, LocalDate endDate, Rating rating, List<CoverageAmount> coverages) {
    }

    /** request 는 모바일 서버가 기본값(시작일·종료일·필수 담보)을 채워 기간계에 보낸 값 */
    record QuoteResult(Product product, QuoteRequest request, Quote quote) {
    }

    record QuoteRequest(LocalDate startDate, LocalDate endDate) {
    }

    record Quote(long days, List<QuoteLine> coverages, BigDecimal totalPremium) {
    }

    record QuoteLine(String cvrgCd, String cvrgNm, BigDecimal isrdAmt, BigDecimal prem) {
    }
}
