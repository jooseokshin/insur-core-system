package com.insur.insurcoresystem.controller;

import static com.insur.insurcoresystem.common.web.CommonMessages.requireBody;
import static com.insur.insurcoresystem.common.web.CommonMessages.success;

import com.insur.insurcoresystem.common.dto.CommonMessage;
import com.insur.insurcoresystem.common.exception.BusinessException;
import com.insur.insurcoresystem.service.contract.ContractAccessPolicy;
import com.insur.insurcoresystem.service.vacct.VirtualAccountService;
import com.insur.insurcoresystem.service.vacct.dto.VirtualAccountRequests;
import com.insur.insurcoresystem.service.vacct.dto.VirtualAccountResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 보험료 가상계좌 배정·조회
 */
@Tag(name = "가상계좌", description = "청약 보험료를 받을 가상계좌 배정과 입금 현황 (입금은 은행 통지로 자동 수납)")
@RestController
@RequestMapping("/api/contract/vacct")
@RequiredArgsConstructor
public class VirtualAccountController {

    private final VirtualAccountService virtualAccountService;

    private static String owner(Authentication authentication) {
        return ContractAccessPolicy.ownContractsOnly(authentication) ? authentication.getName() : null;
    }

    /**
     * 청약에 가상계좌를 배정한다. (POST /api/contract/vacct/issue, AGENT 본인 계약/OPERATOR/ADMIN/CHANNEL 자기 채널)
     *
     * @throws BusinessException 요청 바디 없음(E-CMN-001), 증권번호 없음(E-VAC-001), 계약 없음(E-CTR-010), 청약이 아님(E-VAC-002),
     *                           남은 보험료 없음(E-VAC-003), 배정할 번호 없음(E-VAC-004)
     */
    @Operation(summary = "청약에 가상계좌를 배정한다", description = "이미 배정된 계좌가 있으면 그 계좌를 돌려준다. 고객이 이 계좌로 남은 보험료까지 입금하면 은행 통지로 자동 수납하고, 다 받으면 계좌를 회수한다.\n\n오류: 요청 바디 없음(E-CMN-001), 증권번호 없음(E-VAC-001), 계약 없음(E-CTR-010, 404), 청약이 아님(E-VAC-002, 409), 남은 보험료 없음(E-VAC-003, 409), 배정할 번호 없음(E-VAC-004, 503)")
    @PostMapping("/issue")
    public CommonMessage<VirtualAccountResponses.Inquiry> issue(@RequestBody CommonMessage<VirtualAccountRequests.Contract> request,
                                                                Authentication authentication) {
        return success(request.getHeader(), virtualAccountService.issue(owner(authentication), request.getHeader().getEmpId(),
                requireBody(request).getContractNo()));
    }

    /**
     * 가상계좌와 입금 통지를 조회한다. (POST /api/contract/vacct/inquiry)
     *
     * @throws BusinessException 요청 바디 없음(E-CMN-001), 증권번호 없음(E-VAC-001), 계약 없음(E-CTR-010)
     */
    @Operation(summary = "가상계좌와 입금 현황을 조회한다", description = "배정된 계좌(없으면 마지막으로 배정했던 계좌), 납입 합계와 남은 보험료, 최근 입금 통지 20건(거절 포함).\n\n오류: 요청 바디 없음(E-CMN-001), 증권번호 없음(E-VAC-001), 계약 없음(E-CTR-010, 404)")
    @PostMapping("/inquiry")
    public CommonMessage<VirtualAccountResponses.Inquiry> inquiry(@RequestBody CommonMessage<VirtualAccountRequests.Contract> request,
                                                                  Authentication authentication) {
        return success(request.getHeader(), virtualAccountService.inquiry(owner(authentication), requireBody(request).getContractNo()));
    }
}
