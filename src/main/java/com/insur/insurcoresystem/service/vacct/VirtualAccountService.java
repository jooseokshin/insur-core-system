package com.insur.insurcoresystem.service.vacct;

import static com.insur.insurcoresystem.service.contract.ContractSupport.isReadable;
import static com.insur.insurcoresystem.service.contract.ContractSupport.normalizeEmpId;

import com.insur.insurcoresystem.common.exception.BusinessException;
import com.insur.insurcoresystem.domain.contract.Contract;
import com.insur.insurcoresystem.domain.contract.ContractPayment;
import com.insur.insurcoresystem.domain.contract.ContractStatus;
import com.insur.insurcoresystem.ext.FixedLengthCodec;
import com.insur.insurcoresystem.ext.bank.BankLayouts;
import com.insur.insurcoresystem.ext.fep.FepHeader;
import com.insur.insurcoresystem.ext.fep.FepInboundHandler;
import com.insur.insurcoresystem.mapper.contract.ContractMapper;
import com.insur.insurcoresystem.mapper.contract.ContractPaymentMapper;
import com.insur.insurcoresystem.mapper.vacct.VirtualAccountMapper;
import com.insur.insurcoresystem.service.contract.ContractSupport;
import com.insur.insurcoresystem.service.vacct.dto.VirtualAccountResponses;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 보험료 가상계좌: 청약에 가상계좌를 배정하고, 은행의 입금 통지(V100)를 받아 수납으로 기록한다.
 * <ul>
 *     <li>번호는 은행에서 미리 받은 풀(TB_VACCT)에서 배정한다. 계약당 배정된 계좌는 하나이고, 이미 있으면 그 계좌를 돌려준다.</li>
 *     <li><b>실시간 입금 확인</b>: 은행은 입금을 받기 전에 통지를 보내고, 우리가 0000 으로 답해야 입금을 확정한다.
 *         받을 수 없는 입금은 거절 코드로 답해 돈이 들어오지 않게 한다. 들어온 뒤에 환불하는 것보다 운영 부담과 민원이 적다.
 *         (없는·회수한 계좌 V101, 남은 보험료 초과 V102, 청약이 아니거나 완납 V103, 자동이체 출금 진행 중 V104)</li>
 *     <li>은행은 응답을 못 받으면 같은 거래고유번호로 다시 보낸다. 처음 결과를 그대로 답하고 두 번 수납하지 않는다.</li>
 *     <li>남은 보험료를 다 받거나 계약이 청약 상태를 벗어나면(승인·청약취소) 계좌를 회수한다. 회수한 번호는 30일 뒤에 다른 청약에 배정한다.</li>
 * </ul>
 * 잠금 순서는 계약 → 가상계좌다. 수기 수납·상태 변경도 계약 행을 먼저 잠그므로 같은 순서를 지켜 교착을 피한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VirtualAccountService implements FepInboundHandler {

    /** 개발용 가상계좌 은행 (실제로는 계약한 은행) */
    public static final String BANK_CD = "004";
    /** 회수한 번호를 다시 배정하기까지 기다리는 날 수 */
    public static final int REUSE_AFTER_DAYS = 30;
    public static final String OK = FepHeader.OK;
    public static final String REASON_PAID = "PAID";
    public static final String REASON_STATUS = "STATUS";
    private static final String PAID_BY = "vacct";
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final Set<String> RESULT_FILTERS = Set.of(OK, BankLayouts.VACCT_NO_ACCOUNT, BankLayouts.VACCT_OVER,
            BankLayouts.VACCT_NOT_APPLIED, BankLayouts.VACCT_CMS_IN_FLIGHT, "REJECTED");

    private final VirtualAccountMapper vacctMapper;
    private final ContractMapper contractMapper;
    private final ContractPaymentMapper paymentMapper;
    private final Clock clock;

    /**
     * 청약에 가상계좌를 배정한다. 이미 배정된 계좌가 있으면 그것을 돌려준다(다시 눌러도 번호가 바뀌지 않는다).
     *
     * @param ownerEmpId 본인 계약으로 제한할 사번(설계사·채널). null 이면 제한 없음
     * @throws BusinessException 증권번호 없음(E-VAC-001), 계약 없음(E-CTR-010, 404), 청약이 아님(E-VAC-002, 409),
     *                           남은 보험료 없음(E-VAC-003, 409), 배정할 번호 없음(E-VAC-004, 503)
     */
    @Transactional
    public VirtualAccountResponses.Inquiry issue(String ownerEmpId, String empId, String contractNo) {
        requireContractNo(contractNo);
        Contract contract = contractMapper.findForUpdateByContractNo(contractNo)
                .filter(c -> isReadable(c, ownerEmpId)).orElseThrow(ContractSupport::contractNotFound);
        if (!ContractStatus.APPLIED.getCode().equals(contract.getCtrStatCd())) {
            throw new BusinessException(HttpStatus.CONFLICT, "E-VAC-002", "가상계좌는 청약(10) 상태의 계약에만 배정합니다.");
        }
        if (vacctMapper.findActiveByContract(contractNo).isEmpty()) {
            if (remaining(contract).signum() <= 0) {
                throw new BusinessException(HttpStatus.CONFLICT, "E-VAC-003", "남은 보험료가 없어 가상계좌가 필요 없습니다.");
            }
            LocalDateTime now = LocalDateTime.now(clock);
            VirtualAccountMapper.Vacct free = vacctMapper.lockAssignable(BANK_CD, now.minusDays(REUSE_AFTER_DAYS))
                    .orElseThrow(() -> new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "E-VAC-004",
                            "배정할 가상계좌 번호가 없습니다. 은행에서 번호를 더 받아 풀에 넣어야 합니다."));
            vacctMapper.assign(free.bankCd(), free.vacctNo(), contractNo, now, normalizeEmpId(empId));
            log.info("가상계좌 배정: 증권번호={}, 계좌={}-{}", contractNo, free.bankCd(), free.vacctNo());
        }
        return inquiry(contract);
    }

    /**
     * 계약의 가상계좌와 입금 통지를 조회한다.
     *
     * @throws BusinessException 증권번호 없음(E-VAC-001), 계약 없음(E-CTR-010, 404)
     */
    @Transactional(readOnly = true)
    public VirtualAccountResponses.Inquiry inquiry(String ownerEmpId, String contractNo) {
        requireContractNo(contractNo);
        Contract contract = contractMapper.findById(contractNo)
                .filter(c -> isReadable(c, ownerEmpId)).orElseThrow(ContractSupport::contractNotFound);
        return inquiry(contract);
    }

    /**
     * 받은 입금 통지를 최근 순으로 조회한다 (운영 화면).
     *
     * @throws BusinessException 결과 조건 오류(E-VAC-005)
     */
    @Transactional(readOnly = true)
    public List<VirtualAccountResponses.Deposit> deposits(LocalDate recvDate, String resultCd, Integer limit) {
        String result = StringUtils.hasText(resultCd) ? resultCd : null;
        if (result != null && !RESULT_FILTERS.contains(result)) {
            throw new BusinessException("E-VAC-005", "결과는 0000, V101~V104, REJECTED 중 하나여야 합니다: " + resultCd);
        }
        LocalDate day = recvDate == null ? LocalDate.now(clock) : recvDate;
        return vacctMapper.findDeposits(day.atStartOfDay(), day.plusDays(1).atStartOfDay(), result,
                limit == null ? 200 : Math.max(1, Math.min(limit, 500)));
    }

    /** 배정할 수 있는 번호 수 (운영 화면, 풀이 바닥나기 전에 은행에서 더 받아야 한다) */
    @Transactional(readOnly = true)
    public long assignableCount() {
        return vacctMapper.countAssignable(BANK_CD, LocalDateTime.now(clock).minusDays(REUSE_AFTER_DAYS));
    }

    /**
     * 계약이 청약 상태를 벗어나면(승인·청약취소) 배정된 계좌를 회수한다. 상태 변경 트랜잭션 안에서 계약 행을 잠근 뒤 부른다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void releaseOnStatusChange(String contractNo) {
        if (vacctMapper.releaseActive(contractNo, LocalDateTime.now(clock), REASON_STATUS) > 0) {
            log.info("가상계좌 회수 (청약 상태 종료): 증권번호={}", contractNo);
        }
    }

    // ---- 은행 입금 통지 (FEP 수신 V100) -------------------------------------------------------------------

    @Override
    public String instCd() {
        return BankLayouts.INST;
    }

    @Override
    public String txType() {
        return BankLayouts.VACCT_DEPOSIT;
    }

    /**
     * 입금 통지를 처리한다. 결과(거절 포함)를 남기고 커밋한 뒤 응답코드를 돌려준다.
     */
    @Override
    @Transactional
    public Reply handle(Map<String, String> header, String message) {
        Notice n = Notice.parse(header, message);
        if (n == null) {
            return Reply.of(BankLayouts.FORMAT_ERROR);
        }
        Optional<VirtualAccountResponses.Deposit> replay = vacctMapper.findDepositByTx(n.bankCd(), n.bankTxNo());
        if (replay.isPresent()) {
            log.info("가상계좌 입금 통지 재전송: 거래고유번호={}, 처음 결과={}", n.bankTxNo(), replay.get().resultCd());
            return Reply.of(replay.get().resultCd());
        }
        LocalDateTime now = LocalDateTime.now(clock);

        // 계좌 → 계약을 찾고, 계약 → 계좌 순으로 잠근 뒤 다시 확인한다
        Optional<VirtualAccountMapper.Vacct> found = vacctMapper.find(n.bankCd(), n.vacctNo())
                .filter(v -> "10".equals(v.statCd()));
        if (found.isEmpty()) {
            return reject(n, null, BankLayouts.VACCT_NO_ACCOUNT, "배정되지 않았거나 회수한 가상계좌입니다.", now);
        }
        String contractNo = found.get().contractNo();
        Contract contract = contractMapper.findForUpdateByContractNo(contractNo).orElseThrow();
        Optional<VirtualAccountMapper.Vacct> locked = vacctMapper.lock(n.bankCd(), n.vacctNo())
                .filter(v -> "10".equals(v.statCd()) && contractNo.equals(v.contractNo()));
        if (locked.isEmpty()) {
            return reject(n, null, BankLayouts.VACCT_NO_ACCOUNT, "배정되지 않았거나 회수한 가상계좌입니다.", now);
        }
        replay = vacctMapper.findDepositByTx(n.bankCd(), n.bankTxNo());   // 잠금을 기다리는 동안 같은 통지가 처리됐을 수 있다
        if (replay.isPresent()) {
            return Reply.of(replay.get().resultCd());
        }

        BigDecimal remaining = remaining(contract);
        if (!ContractStatus.APPLIED.getCode().equals(contract.getCtrStatCd()) || remaining.signum() <= 0) {
            return reject(n, contractNo, BankLayouts.VACCT_NOT_APPLIED, "청약 상태가 아니거나 이미 보험료를 다 받은 계약입니다.", now);
        }
        if (paymentMapper.countDebitsInFlight(contractNo) > 0) {
            return reject(n, contractNo, BankLayouts.VACCT_CMS_IN_FLIGHT, "자동이체 출금 결과를 기다리는 중이라 입금을 받지 않습니다.", now);
        }
        if (n.amount().compareTo(remaining) > 0) {
            return reject(n, contractNo, BankLayouts.VACCT_OVER, "입금액이 남은 보험료(" + remaining.toPlainString() + "원)보다 많습니다.", now);
        }

        ContractPayment payment = ContractPayment.builder()
                .contractNo(contractNo).payAmt(n.amount()).payMethod(ContractPayment.METHOD_VACCT).empId(PAID_BY)
                .globalTxId("VACCT-" + n.bankCd() + "-" + n.bankTxNo()).paidDt(now)
                .build();
        paymentMapper.insert(payment);
        boolean paidUp = remaining.subtract(n.amount()).signum() == 0;
        vacctMapper.insertDeposit(deposit(n, contractNo, OK, paidUp ? "수납 (완납, 계좌 회수)" : "수납", payment.getPaymentId(), now));
        if (paidUp) {
            vacctMapper.releaseActive(contractNo, now, REASON_PAID);
        }
        log.info("가상계좌 입금 수납: 증권번호={}, 금액={}, 남은 보험료={}", contractNo, n.amount(), remaining.subtract(n.amount()));
        return Reply.of(OK);
    }

    private Reply reject(Notice n, String contractNo, String code, String message, LocalDateTime now) {
        if (vacctMapper.insertDeposit(deposit(n, contractNo, code, message, null, now)) == 0) {
            // 같은 통지가 동시에 들어와 먼저 기록됐다: 그 결과로 답한다
            return Reply.of(vacctMapper.findDepositByTx(n.bankCd(), n.bankTxNo()).map(VirtualAccountResponses.Deposit::resultCd).orElse(code));
        }
        log.info("가상계좌 입금 거절: 계좌={}-{}, 금액={}, 사유={} {}", n.bankCd(), n.vacctNo(), n.amount(), code, message);
        return Reply.of(code);
    }

    private static VirtualAccountMapper.NewDeposit deposit(Notice n, String contractNo, String code, String message, Long paymentId,
                                                           LocalDateTime now) {
        return VirtualAccountMapper.NewDeposit.builder()
                .bankCd(n.bankCd()).bankTxNo(n.bankTxNo()).vacctNo(n.vacctNo()).contractNo(contractNo)
                .depositorNm(n.depositorNm()).amount(n.amount()).depositDt(n.depositDt()).recvDt(now)
                .resultCd(code).resultMsg(message).paymentId(paymentId)
                .build();
    }

    /** 입금 통지 개별부. 형식이 맞지 않으면 null */
    record Notice(String bankTxNo, String bankCd, String vacctNo, BigDecimal amount, String depositorNm, LocalDateTime depositDt) {

        static Notice parse(Map<String, String> header, String message) {
            try {
                Map<String, String> body = FixedLengthCodec.decode(BankLayouts.VACCT_DEPOSIT_REQ, message, FepHeader.LENGTH);
                BigDecimal amount = new BigDecimal(body.get("amount"));
                String bankTxNo = header.get("traceNo").trim();
                String vacctNo = body.get("vacctNo").trim();
                if (amount.signum() <= 0 || bankTxNo.isEmpty() || vacctNo.isEmpty()) {
                    return null;
                }
                String depositor = body.get("depositorNm").trim();
                return new Notice(bankTxNo, body.get("bankCd").trim(), vacctNo, amount, depositor.isEmpty() ? "-" : depositor,
                        LocalDateTime.parse(body.get("depositDt"), TS));
            } catch (RuntimeException e) {   // 숫자·날짜 형식 오류, 개별부 길이 부족
                return null;
            }
        }
    }

    private VirtualAccountResponses.Inquiry inquiry(Contract contract) {
        String contractNo = contract.getContractNo();
        BigDecimal paid = paymentMapper.sumPaid(contractNo);
        VirtualAccountResponses.Account account = vacctMapper.findActiveByContract(contractNo)
                .or(() -> vacctMapper.findLatestByContract(contractNo))
                .map(v -> new VirtualAccountResponses.Account(v.bankCd(), v.vacctNo(), v.statCd(), v.assignDt(), v.releaseDt(), v.releaseRsn()))
                .orElse(null);
        return new VirtualAccountResponses.Inquiry(contractNo, contract.getCtrStatCd(), contract.getTotalPremium(), paid,
                contract.getTotalPremium().subtract(paid).max(BigDecimal.ZERO), account, vacctMapper.findDepositsByContract(contractNo));
    }

    private BigDecimal remaining(Contract contract) {
        return contract.getTotalPremium().subtract(paymentMapper.sumPaid(contract.getContractNo()));
    }

    private static void requireContractNo(String contractNo) {
        if (!StringUtils.hasText(contractNo)) {
            throw new BusinessException("E-VAC-001", "증권번호를 입력해야 합니다.");
        }
    }
}
