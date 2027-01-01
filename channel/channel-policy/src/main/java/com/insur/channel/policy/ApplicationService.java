package com.insur.channel.policy;

import com.insur.channel.common.ChannelException;
import com.insur.channel.coreclient.CoreApi;
import com.insur.channel.customer.CustomerService;
import com.insur.channel.policy.mapper.CustContractMapper;
import com.insur.channel.product.QuoteService;
import com.insur.channel.product.RatingGuide;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * 로그인한 고객의 청약 (웹·앱 공통, 가입 경로는 {@link EntryPath} 로 남긴다). 다이렉트는 계약자 = 피보험자 = 고객 본인만 받는다(대리 가입 없음).
 * <ol>
 *     <li>상품 설명(중요 사항)을 확인했다는 표시가 있어야 한다 (설명의무를 화면으로 대신하므로 기록을 남긴다)</li>
 *     <li>나이는 고객 생년월일과 보험 시작일로 채널계가 넣는다 (고객이 적은 나이는 쓰지 않는다)</li>
 *     <li>보험료는 기간계에서 다시 산출해 그 값으로 청약한다 (화면이 보낸 보험료는 믿지 않는다)</li>
 *     <li>멱등: 화면이 청약 화면을 열 때 만든 Idempotency-Key 로 기간계 거래 ID(CH-키)를 만든다.
 *     응답을 못 받아 다시 보내면 기간계가 처음 결과를 주고, 연결 행이 없으면 그때 넣는다</li>
 * </ol>
 */
@Service
public class ApplicationService {

    private final CoreApi core;
    private final QuoteService quotes;
    private final CustomerService customers;
    private final CustContractMapper mapper;
    private final Clock clock;
    private final EntryPath entryPath;

    public ApplicationService(CoreApi core, QuoteService quotes, CustomerService customers, CustContractMapper mapper, Clock clock,
                              EntryPath entryPath) {
        this.core = core;
        this.quotes = quotes;
        this.customers = customers;
        this.mapper = mapper;
        this.clock = clock;
        this.entryPath = entryPath;
    }

    public record ApplicationInput(String prdCd, LocalDate startDate, LocalDate endDate, CoreApi.Rating rating,
                                   List<CoreApi.CoverageAmount> coverages, Boolean explanationConfirmed, Boolean creditInfoConsent) {
    }

    public record ApplicationResult(String contractNo, String applNo, String ctrStatCd, java.math.BigDecimal totalPremium) {
    }

    /**
     * 청약한다.
     *
     * @throws ChannelException 설명 확인 없음(E-APP-001), 실손 동의 없음(E-APP-002), 멱등 키(E-APP-003), 다른 고객의 키(E-APP-004),
     *                          기간계 오류는 그 코드 그대로
     */
    public ApplicationResult apply(String custNo, String idempotencyKey, ApplicationInput in) {
        if (idempotencyKey == null || !idempotencyKey.matches("[A-Za-z0-9-]{16,60}")) {
            throw new ChannelException("E-APP-003", "Idempotency-Key 헤더(16~60자 영문·숫자·-)가 필요합니다.");
        }
        String globalTxId = "CH-" + idempotencyKey;
        var existing = mapper.findByGlobalTxId(globalTxId);
        if (existing.isPresent()) {
            return replay(custNo, existing.get());
        }
        if (!Boolean.TRUE.equals(in.explanationConfirmed())) {
            throw new ChannelException("E-APP-001", "상품 설명서와 중요 사항을 확인해 주세요.");
        }
        CustomerService.CustomerInfo cust = customers.find(custNo)
                .orElseThrow(() -> new ChannelException(HttpStatus.UNAUTHORIZED, "E-CUS-004", "다시 로그인해 주세요."));

        // 나이는 생년월일로: 견적 요청의 시작일을 먼저 정해야 하므로 기본값을 채운 요청을 한 번 만든다
        CoreApi.QuoteRequest draft = quotes.toRequest(new QuoteService.QuoteInput(in.prdCd(), in.startDate(), in.endDate(), in.rating(), in.coverages()));
        boolean medical = RatingGuide.MEDICAL.equals(draft.insrClsCd());
        if (medical && !Boolean.TRUE.equals(in.creditInfoConsent())) {
            throw new ChannelException("E-APP-002", "실손의료보험은 중복 가입 확인을 위해 신용정보 조회 동의가 필요합니다.");
        }
        CoreApi.Rating rating = withAge(draft.insrClsCd(), in.rating(), Period.between(cust.birthDate(), draft.startDate()).getYears());
        CoreApi.QuoteRequest req = new CoreApi.QuoteRequest(draft.insrClsCd(), draft.prdCd(), draft.startDate(), draft.endDate(),
                rating, draft.coverages());
        CoreApi.Quote quote = core.quote(req);

        LocalDateTime explainedAt = LocalDateTime.now(clock);
        CoreApi.Applied applied = core.apply(globalTxId, new CoreApi.ApplyRequest(
                req.insrClsCd(), req.prdCd(), req.startDate(), req.endDate(), custNo, custNo, quote.totalPremium(), rating,
                medical ? Boolean.TRUE : null,
                quote.coverages().stream().map(c -> new CoreApi.ApplyCoverage(c.cvrgCd(), c.isrdAmt(), c.prem())).toList()));
        try {
            mapper.insert(new CustContractMapper.CustContract(applied.contractNo(), custNo, applied.applNo(), req.prdCd(), globalTxId,
                    explainedAt, LocalDateTime.now(clock), entryPath.name()));
        } catch (DuplicateKeyException e) {
            // 같은 키로 동시에 두 번 들어옴: 먼저 넣은 쪽이 있다
            return replay(custNo, mapper.findByGlobalTxId(globalTxId).orElseThrow(() -> e));
        }
        return new ApplicationResult(applied.contractNo(), applied.applNo(), applied.ctrStatCd(), applied.totalPremium());
    }

    private ApplicationResult replay(String custNo, CustContractMapper.CustContract row) {
        if (!row.custNo().equals(custNo)) {
            throw new ChannelException(HttpStatus.CONFLICT, "E-APP-004", "이미 쓴 Idempotency-Key 입니다. 청약 화면을 다시 열어 주세요.");
        }
        CoreApi.Contract c = core.contract(row.contractNo());
        return new ApplicationResult(c.contractNo(), c.applNo(), c.ctrStatCd(), c.totalPremium());
    }

    /** 생년월일로 계산한 나이를 그 종목이 쓰는 칸에 넣는다 */
    static CoreApi.Rating withAge(String insrClsCd, CoreApi.Rating in, int age) {
        CoreApi.Rating r = in == null ? new CoreApi.Rating(null, null, null, null, null) : in;
        boolean driver = RatingGuide.fields(insrClsCd).stream().anyMatch(f -> f.key().equals("driverAge"));
        boolean insured = RatingGuide.fields(insrClsCd).stream().anyMatch(f -> f.key().equals("insuredAge"));
        return new CoreApi.Rating(driver ? Integer.valueOf(age) : null, r.discountGrade(), r.structureGrade(), r.travelRegion(),
                insured ? Integer.valueOf(age) : null);
    }
}
