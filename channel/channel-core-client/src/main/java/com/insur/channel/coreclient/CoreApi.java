package com.insur.channel.coreclient;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 기간계 API (채널 시스템 토큰으로 부를 수 있는 것만). 채널계에서 기간계를 부르는 유일한 통로다.
 * 기간계는 채널 토큰의 계약만 보여 준다(접수자 = 채널 클라이언트 ID). 고객별 범위는 채널계가 따로 지킨다.
 */
public interface CoreApi {

    /** 상품 목록 (onSaleOnly 면 오늘 판매 중인 것만) */
    List<Product> products(String insrClsCd, boolean onSaleOnly);

    /** 보험료 산출 (판매채널은 기간계가 채널 토큰으로 정한다: 다이렉트 할인 반영) */
    Quote quote(QuoteRequest request);

    /**
     * 청약. 같은 globalTxId 로 다시 보내면 기간계가 처음 결과를 돌려준다.
     */
    Applied apply(String globalTxId, ApplyRequest request);

    /** 계약 조회 */
    Contract contract(String contractNo);

    /** 가상계좌 배정 (이미 있으면 그 계좌) */
    VirtualAccount issueVirtualAccount(String contractNo);

    /** 가상계좌·남은 보험료 조회 */
    VirtualAccount virtualAccount(String contractNo);

    // ---- 기간계 전문 개별부 (필요한 칸만) ----

    record Product(String prdCd, String prdNm, String insrClsCd, String prdDesc, LocalDate saleFrom, LocalDate saleTo,
                   Integer minTermDays, Integer maxTermDays, boolean onSale, List<ProductCoverage> coverages) {
    }

    record ProductCoverage(String cvrgCd, String cvrgNm, String cvrgType, boolean required, BigDecimal minIsrdAmt,
                           BigDecimal maxIsrdAmt, BigDecimal deductibleAmt) {
    }

    record Rating(Integer driverAge, String discountGrade, String structureGrade, String travelRegion, Integer insuredAge) {
    }

    record CoverageAmount(String cvrgCd, BigDecimal isrdAmt) {
    }

    record QuoteRequest(String insrClsCd, String prdCd, LocalDate startDate, LocalDate endDate, Rating rating,
                        List<CoverageAmount> coverages) {
    }

    record Quote(String insrClsCd, long days, List<String> requiredFactors, BigDecimal combinedFactor,
                 List<QuoteCoverage> coverages, BigDecimal totalPremium) {
    }

    record QuoteCoverage(String cvrgCd, String cvrgNm, BigDecimal isrdAmt, BigDecimal annualRate, BigDecimal prem) {
    }

    record ApplyCoverage(String cvrgCd, BigDecimal isrdAmt, BigDecimal prem) {
    }

    record ApplyRequest(String insrClsCd, String prdCd, LocalDate startDate, LocalDate endDate, String policyholderId,
                        String insuredId, BigDecimal totalPremium, Rating rating, Boolean creditInfoConsent,
                        List<ApplyCoverage> coverages) {
    }

    record Applied(String contractNo, String applNo, String ctrStatCd, BigDecimal totalPremium) {
    }

    record Contract(String contractNo, String applNo, String insrClsCd, String prdCd, String prdNm, String ctrStatCd,
                    LocalDate startDate, LocalDate endDate, String policyholderId, String insuredId, BigDecimal totalPremium,
                    LocalDateTime sysRegDt, LocalDate termDate, List<QuoteCoverage> coverages) {
    }

    record VirtualAccount(String contractNo, String ctrStatCd, BigDecimal totalPremium, BigDecimal paidTotal,
                          BigDecimal remaining, Account account) {
    }

    /** statCd: 10 배정(입금 받음), 90 회수 */
    record Account(String bankCd, String vacctNo, String statCd, LocalDateTime assignDt, LocalDateTime releaseDt, String releaseRsn) {
    }
}
