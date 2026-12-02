package com.insur.channel.policy;

import com.insur.channel.common.ChannelException;
import com.insur.channel.coreclient.CoreApi;
import com.insur.channel.policy.mapper.CustContractMapper;
import com.insur.channel.product.ProductCatalog;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * 내 계약. 이 고객이 채널로 가입한 계약(TB_CUST_CONTRACT)만 보여 준다. 남의 계약 번호는 없는 계약과 같이 답한다.
 */
@Service
public class MyContractService {

    public static final int LIST_LIMIT = 50;

    private final CoreApi core;
    private final CustContractMapper mapper;
    private final ProductCatalog catalog;

    public MyContractService(CoreApi core, CustContractMapper mapper, ProductCatalog catalog) {
        this.core = core;
        this.mapper = mapper;
        this.catalog = catalog;
    }

    public record Summary(String contractNo, String prdCd, String prdNm, String ctrStatCd, java.time.LocalDate startDate,
                          java.time.LocalDate endDate, java.math.BigDecimal totalPremium, String entryPath) {
    }

    public List<Summary> list(String custNo) {
        return mapper.findByCustNo(custNo, LIST_LIMIT).stream().map(row -> {
            CoreApi.Contract c = core.contract(row.contractNo());
            return new Summary(c.contractNo(), c.prdCd(), c.prdNm(), c.ctrStatCd(), c.startDate(), c.endDate(), c.totalPremium(),
                    row.entryPath());
        }).toList();
    }

    public CoreApi.Contract detail(String custNo, String contractNo) {
        own(custNo, contractNo);
        CoreApi.Contract c = core.contract(contractNo);
        if (c.coverages() == null || c.prdCd() == null) {
            return c;
        }
        // 기간계 계약 조회에는 담보 이름이 없다: 상품 구성에서 채운다 (판매가 끝난 상품이면 코드 그대로)
        Map<String, String> names = catalog.find(c.prdCd()).map(p -> p.coverages().stream()
                .collect(Collectors.toMap(CoreApi.ProductCoverage::cvrgCd, CoreApi.ProductCoverage::cvrgNm))).orElse(Map.of());
        return new CoreApi.Contract(c.contractNo(), c.applNo(), c.insrClsCd(), c.prdCd(), c.prdNm(), c.ctrStatCd(), c.startDate(),
                c.endDate(), c.policyholderId(), c.insuredId(), c.totalPremium(), c.sysRegDt(), c.termDate(),
                c.coverages().stream().map(x -> new CoreApi.QuoteCoverage(x.cvrgCd(), x.cvrgNm() != null ? x.cvrgNm()
                        : names.getOrDefault(x.cvrgCd(), x.cvrgCd()), x.isrdAmt(), x.annualRate(), x.prem())).toList());
    }

    /** 가상계좌 안내 (없으면 배정). 청약 상태이고 남은 보험료가 있을 때만 기간계가 배정한다 */
    public CoreApi.VirtualAccount issueVirtualAccount(String custNo, String contractNo) {
        own(custNo, contractNo);
        return core.issueVirtualAccount(contractNo);
    }

    public CoreApi.VirtualAccount virtualAccount(String custNo, String contractNo) {
        own(custNo, contractNo);
        return core.virtualAccount(contractNo);
    }

    private void own(String custNo, String contractNo) {
        mapper.findByContractNo(contractNo == null ? "" : contractNo)
                .filter(r -> r.custNo().equals(custNo))
                .orElseThrow(() -> new ChannelException(HttpStatus.NOT_FOUND, "E-CTR-010", "계약을 찾을 수 없습니다."));
    }
}
