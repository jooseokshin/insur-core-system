import { useState } from 'react';
import { contractApi } from '../../api/endpoints';
import { useAuth } from '../../auth/AuthProvider';
import { BANKS, VACCT_RESULTS, VACCT_STAT, nameOf } from '../../common/codes';
import { dateTime, money } from '../../common/format';
import { Badge, DataTable, ErrorBox, InfoGrid, Panel, useLoad } from '../../components/ui';

// 보험료 가상계좌: 청약에 계좌를 배정하면 고객이 그 계좌로 입금하고, 은행 입금 통지로 자동 수납한다.
// 남은 보험료보다 많은 입금, 회수한 계좌 입금은 은행 단계에서 거절된다.

function tone(list, code) {
  return list.find((x) => x.code === code)?.tone;
}

export function VirtualAccountPanel({ contract, version, onDone }) {
  const { hasAny } = useAuth();
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const data = useLoad(() => contractApi.vacctInquiry(contract.contractNo), [contract.contractNo, version]);
  const d = data.data;
  const a = d?.account;
  const assigned = a?.statCd === '10';
  const canIssue = hasAny('AGENT', 'OPERATOR', 'ADMIN') && contract.ctrStatCd === '10' && !assigned && d?.remaining > 0;

  const issue = async () => {
    setBusy(true);
    setError(null);
    try {
      await contractApi.vacctIssue(contract.contractNo);
      onDone('가상계좌를 배정했습니다. 고객에게 계좌번호와 남은 보험료를 안내하세요.');
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  };

  if (contract.ctrStatCd !== '10' && (!d || !a)) {
    return null;   // 청약이 아니고 배정한 적도 없으면 보여 줄 것이 없다
  }
  return (
    <Panel title="보험료 가상계좌" actions={canIssue && (
      <button type="button" id="vacct-issue" className="btn" disabled={busy} onClick={issue}>{busy ? '배정 중…' : '가상계좌 배정'}</button>
    )}>
      <ErrorBox error={error || data.error} onClose={() => setError(null)} />
      {d && !a && <p className="muted">배정된 가상계좌가 없습니다. 배정하면 고객이 그 계좌로 남은 보험료({money(d.remaining)}원)까지 입금할 수 있고, 은행 입금 통지로 바로 수납됩니다.</p>}
      {a && (
        <InfoGrid items={[
          ['상태', <Badge key="s" tone={tone(VACCT_STAT, a.statCd)}>{nameOf(VACCT_STAT, a.statCd)}</Badge>],
          ['입금 계좌', <span key="a">{nameOf(BANKS, a.bankCd)} <strong className="mono" id="vacct-no">{a.vacctNo}</strong></span>],
          ['받을 금액', assigned ? <strong key="r">{money(d.remaining)}원</strong> : '-'],
          ['배정', dateTime(a.assignDt)],
          ...(a.releaseDt ? [['회수', `${dateTime(a.releaseDt)} (${a.releaseRsn === 'PAID' ? '보험료를 다 받음' : '청약 상태 종료'})`]] : []),
        ]} />
      )}
      {d?.deposits?.length > 0 && (
        <DataTable rowKey={(r) => r.depositId} rows={d.deposits} columns={[
          { key: 'recvDt', title: '통지 일시', render: (r) => dateTime(r.recvDt) },
          { key: 'depositorNm', title: '입금자' },
          { key: 'amount', title: '금액', align: 'right', render: (r) => money(r.amount) },
          { key: 'resultCd', title: '결과', render: (r) => <Badge tone={r.resultCd === '0000' ? 'ok' : 'danger'}>{nameOf(VACCT_RESULTS, r.resultCd)}</Badge> },
          { key: 'resultMsg', title: '설명', render: (r) => <span className="wrap small">{r.resultMsg}</span> },
        ]} />
      )}
      {assigned && <p className="muted small">남은 보험료보다 많이 입금하면 은행이 입금을 받지 않습니다. 다 받으면 계좌를 회수하고, 회수한 번호는 30일 뒤에 다른 청약에 배정합니다.</p>}
    </Panel>
  );
}
