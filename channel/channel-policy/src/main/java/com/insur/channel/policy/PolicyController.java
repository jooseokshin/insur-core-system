package com.insur.channel.policy;

import com.insur.channel.coreclient.CoreApi;
import java.security.Principal;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * 청약과 내 계약 (로그인한 고객만. Principal 이름 = 고객번호).
 */
@RestController
public class PolicyController {

    private final ApplicationService applications;
    private final MyContractService contracts;

    public PolicyController(ApplicationService applications, MyContractService contracts) {
        this.applications = applications;
        this.contracts = contracts;
    }

    @PostMapping("/api/applications")
    public ApplicationService.ApplicationResult apply(Principal principal,
                                                      @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                      @RequestBody ApplicationService.ApplicationInput in) {
        return applications.apply(principal.getName(), key, in);
    }

    @GetMapping("/api/my/contracts")
    public List<MyContractService.Summary> list(Principal principal) {
        return contracts.list(principal.getName());
    }

    @GetMapping("/api/my/contracts/{contractNo}")
    public CoreApi.Contract detail(Principal principal, @PathVariable String contractNo) {
        return contracts.detail(principal.getName(), contractNo);
    }

    @GetMapping("/api/my/contracts/{contractNo}/vacct")
    public CoreApi.VirtualAccount virtualAccount(Principal principal, @PathVariable String contractNo) {
        return contracts.virtualAccount(principal.getName(), contractNo);
    }

    @PostMapping("/api/my/contracts/{contractNo}/vacct")
    public CoreApi.VirtualAccount issueVirtualAccount(Principal principal, @PathVariable String contractNo) {
        return contracts.issueVirtualAccount(principal.getName(), contractNo);
    }
}
