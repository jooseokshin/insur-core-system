package com.insur.channel.mcp;

import com.insur.channel.common.ChannelException;
import com.insur.channel.mcp.mobile.MobileApi;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

/**
 * 외부 AI 에 여는 MCP 도구. 모두 로그인이 필요 없고 개인정보를 받지 않으며 아무것도 바꾸지 않는다(읽기 전용).
 * 청약은 도구로 하지 않는다: 가입 링크만 주고, 고객이 홈페이지에서 본인인증·상품 설명 확인을 거쳐 직접 한다
 * (docs/compliance/channel-mcp.md).
 * 상품·견적 데이터는 모바일 앱 서버의 공개 API({@link MobileApi})로 얻는다. 판매 상품 캐시와 견적 기본값(시작일, 기간, 필수 담보)은
 * 모바일 서버가 정하므로 앱 화면과 AI 가 같은 견적을 받는다.
 */
@Component
public class InsuranceMcpTools {

    /** 모든 결과에 붙이는 안내 (AI 가 답에 그대로 옮기도록) */
    static final String NOTICE = "이 정보는 참고용 안내이며 보험 가입 권유가 아닙니다. 보장 내용과 보험료는 가입 전에 홈페이지의 상품 설명서와 약관으로 확인해야 하고, "
            + "실제 보험료는 청약할 때 본인 생년월일로 다시 계산됩니다. (개발용 표본 요율이며 실제 판매 상품이 아닙니다)";

    private final MobileApi mobile;
    private final McpGuard guard;
    private final McpProperties props;

    public InsuranceMcpTools(MobileApi mobile, McpGuard guard, McpProperties props) {
        this.mobile = mobile;
        this.guard = guard;
        this.props = props;
    }

    // ---- 결과 형식 ----

    public record ProductSummary(String prdCd, String prdNm, String insuranceClass, String description, String term) {
    }

    public record ProductList(List<ProductSummary> products, String notice) {
    }

    public record CoverageInfo(String cvrgCd, String cvrgNm, String type, boolean required, BigDecimal minInsuredAmount,
                               BigDecimal maxInsuredAmount, BigDecimal deductible) {
    }

    public record InputInfo(String key, String label, List<String> allowedValues, Integer min, Integer max) {
    }

    public record ProductDetail(String prdCd, String prdNm, String insuranceClass, String description, String term,
                                LocalDate saleTo, List<CoverageInfo> coverages, List<InputInfo> quoteInputs,
                                boolean creditInfoConsentRequired, String notice) {
    }

    public record QuoteLine(String cvrgCd, String cvrgNm, BigDecimal insuredAmount, BigDecimal premium) {
    }

    public record QuoteAnswer(String prdCd, String prdNm, LocalDate startDate, LocalDate endDate, long days,
                              List<QuoteLine> coverages, BigDecimal totalPremium, String applicationUrl, String notice) {
    }

    public record CoverageChoice(@McpToolParam(description = "담보 코드 (get_product 의 cvrgCd)") String cvrgCd,
                                 @McpToolParam(required = false, description = "가입금액(원). 비우면 최소 가입금액") Long insuredAmount) {
    }

    public record ApplicationLink(String url, String howTo, String notice) {
    }

    // ---- 도구 ----

    @McpTool(name = "list_products", title = "보험 상품 목록",
            description = "다이렉트로 가입할 수 있는 판매 중인 보험 상품 목록을 준다. insuranceClass 로 종목을 고를 수 있다 "
                    + "(01 자동차, 02 화재, 03 운전자, 04 해외여행, 05 실손의료).",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public ProductList listProducts(
            @McpToolParam(required = false, description = "보험종목 코드 01~05. 비우면 전체") String insuranceClass) {
        return guard.call("list_products", "insuranceClass=" + insuranceClass, () -> new ProductList(
                mobile.products().stream()
                        .filter(v -> insuranceClass == null || insuranceClass.isBlank() || v.product().insrClsCd().equals(insuranceClass.trim()))
                        .map(v -> new ProductSummary(v.product().prdCd(), v.product().prdNm(), v.className(), v.product().prdDesc(),
                                term(v.product())))
                        .toList(),
                NOTICE));
    }

    @McpTool(name = "get_product", title = "보험 상품 설명",
            description = "상품 하나의 담보 구성(필수·선택, 가입금액 범위, 자기부담금), 가입 기간, 견적에 필요한 입력을 준다.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public ProductDetail getProduct(@McpToolParam(description = "상품 코드 (list_products 의 prdCd)") String prdCd) {
        return guard.call("get_product", "prdCd=" + prdCd, () -> {
            MobileApi.ProductView v = mobile.product(prdCd);
            MobileApi.Product p = v.product();
            return new ProductDetail(p.prdCd(), p.prdNm(), v.className(), p.prdDesc(), term(p), p.saleTo(),
                    p.coverages().stream().map(c -> new CoverageInfo(c.cvrgCd(), c.cvrgNm(), "MAIN".equals(c.cvrgType()) ? "기본" : "특약",
                            c.required(), c.minIsrdAmt(), c.maxIsrdAmt(), c.deductibleAmt())).toList(),
                    v.ratingFields().stream().map(f -> new InputInfo(
                            f.derivedFromBirth() ? "age" : f.key(), f.derivedFromBirth() ? "만 나이" : f.label(),
                            f.options() == null ? List.of() : f.options().stream().map(o -> o.code() + " " + o.name()).toList(),
                            f.min(), f.max())).toList(),
                    v.creditInfoConsentRequired(), NOTICE);
        });
    }

    @McpTool(name = "quote_premium", title = "보험료 견적",
            description = "상품과 조건으로 예상 보험료를 계산한다. 이름·연락처 같은 개인정보는 받지 않는다. "
                    + "나이와 종목별 입력(get_product 의 quoteInputs)을 넣는다. 담보를 비우면 필수 담보를 최소 가입금액으로 계산한다.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public QuoteAnswer quotePremium(
            @McpToolParam(description = "상품 코드") String prdCd,
            @McpToolParam(required = false, description = "보험 시작일 yyyy-MM-dd (내일부터 90일 안). 비우면 내일") String startDate,
            @McpToolParam(required = false, description = "보험 종료일 yyyy-MM-dd. 비우면 1년 (여행자보험은 7일)") String endDate,
            @McpToolParam(required = false, description = "만 나이 (자동차·운전자는 운전자, 여행·실손은 피보험자)") Integer age,
            @McpToolParam(required = false, description = "자동차: 할인할증 등급 1~5 (3 기본)") String discountGrade,
            @McpToolParam(required = false, description = "화재: 건물 구조 등급 1~3") String structureGrade,
            @McpToolParam(required = false, description = "해외여행: 여행 지역 ASIA, EUROPE, AMERICA, ETC") String travelRegion,
            @McpToolParam(required = false, description = "고를 담보와 가입금액. 비우면 필수 담보만") List<CoverageChoice> coverages) {
        String args = "prdCd=" + prdCd + ",start=" + startDate + ",end=" + endDate + ",age=" + age + ",dg=" + discountGrade
                + ",sg=" + structureGrade + ",tr=" + travelRegion + ",cv=" + (coverages == null ? 0 : coverages.size());
        return guard.call("quote_premium", args, () -> {
            // 나이를 어느 칸에 넣을지는 상품의 입력 항목으로 정한다 (자동차·운전자 = 운전자 나이, 여행·실손 = 피보험자 나이)
            MobileApi.ProductView v = mobile.product(prdCd);
            boolean driver = v.ratingFields().stream().anyMatch(f -> f.key().equals("driverAge"));
            boolean insured = v.ratingFields().stream().anyMatch(f -> f.key().equals("insuredAge"));
            MobileApi.Rating rating = new MobileApi.Rating(driver ? age : null, blank(discountGrade), blank(structureGrade),
                    blank(travelRegion) == null ? null : travelRegion.trim().toUpperCase(), insured ? age : null);
            List<MobileApi.CoverageAmount> cv = new ArrayList<>();
            if (coverages != null) {
                for (CoverageChoice c : coverages) {
                    cv.add(new MobileApi.CoverageAmount(c.cvrgCd(), c.insuredAmount() == null ? null : BigDecimal.valueOf(c.insuredAmount())));
                }
            }
            MobileApi.QuoteResult r = mobile.quote(new MobileApi.QuoteInput(prdCd, date(startDate), date(endDate), rating, cv));
            MobileApi.Product p = r.product();
            return new QuoteAnswer(p.prdCd(), p.prdNm(), r.request().startDate(), r.request().endDate(), r.quote().days(),
                    r.quote().coverages().stream().map(c -> new QuoteLine(c.cvrgCd(), c.cvrgNm(), c.isrdAmt(), c.prem())).toList(),
                    r.quote().totalPremium(), link(p.prdCd(), r.request().startDate(), r.request().endDate()), NOTICE);
        });
    }

    @McpTool(name = "get_application_link", title = "가입 페이지 링크",
            description = "고객이 직접 가입할 수 있는 홈페이지 링크를 준다. AI 가 대신 가입하지 않는다: 고객이 링크에서 본인인증, "
                    + "상품 설명 확인, 청약을 직접 한다.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public ApplicationLink applicationLink(
            @McpToolParam(description = "상품 코드") String prdCd,
            @McpToolParam(required = false, description = "보험 시작일 yyyy-MM-dd") String startDate,
            @McpToolParam(required = false, description = "보험 종료일 yyyy-MM-dd") String endDate) {
        return guard.call("get_application_link", "prdCd=" + prdCd, () -> {
            MobileApi.Product p = mobile.product(prdCd).product();
            return new ApplicationLink(link(p.prdCd(), date(startDate), date(endDate)),
                    "링크에서 휴대폰 본인인증으로 가입·로그인한 뒤 상품 설명을 확인하고 청약합니다. 보험료는 가상계좌로 냅니다.", NOTICE);
        });
    }

    private String link(String prdCd, LocalDate start, LocalDate end) {
        StringBuilder sb = new StringBuilder(props.webBaseUrl()).append("/apply?prdCd=").append(URLEncoder.encode(prdCd, StandardCharsets.UTF_8));
        if (start != null) {
            sb.append("&startDate=").append(start);
        }
        if (end != null) {
            sb.append("&endDate=").append(end);
        }
        return sb.toString();
    }

    private static String term(MobileApi.Product p) {
        if (p.minTermDays() == null && p.maxTermDays() == null) {
            return "제한 없음 (보통 1년)";
        }
        return (p.minTermDays() == null ? "" : p.minTermDays() + "일") + " ~ " + (p.maxTermDays() == null ? "" : p.maxTermDays() + "일");
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static LocalDate date(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim());
        } catch (DateTimeParseException e) {
            throw new ChannelException("E-MCP-002", "날짜는 yyyy-MM-dd 로 넣어 주세요: " + s);
        }
    }
}
