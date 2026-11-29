import { useEffect, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { amount, api, STAT, won } from '../api.js';

const BANKS = { '004': '모의은행 (004)' };

/** 계약 상세와 보험료 납입 안내 (가상계좌) */
export default function ContractPage() {
  const { contractNo } = useParams();
  const [params] = useSearchParams();
  const [c, setC] = useState(null);
  const [va, setVa] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const base = '/api/my/contracts/' + encodeURIComponent(contractNo);

  useEffect(() => {
    api(base).then((x) => {
      setC(x);
      if (x.ctrStatCd === '10') api(base + '/vacct').then(setVa).catch(() => {});
    }).catch(setError);
  }, [base]);

  const issue = async () => {
    setBusy(true); setError(null);
    try { setVa(await api(base + '/vacct', { method: 'POST' })); } catch (e) { setError(e); } finally { setBusy(false); }
  };

  if (!c) return error ? <p className="error">{error.message} <Link to="/my">내 계약</Link></p> : <p className="muted">불러오는 중…</p>;
  const assigned = va?.account?.statCd === '10';
  return (
    <>
      <p className="crumb"><Link to="/my">내 계약</Link> › {c.contractNo}</p>
      {params.get('new') && <p className="ok">청약을 받았습니다. 아래 가상계좌로 보험료를 내 주시면 심사 후 계약이 시작됩니다.</p>}
      <h1>{c.prdNm}</h1>
      <dl className="kv">
        <dt>증권번호</dt><dd>{c.contractNo}</dd>
        <dt>상태</dt><dd>{STAT[c.ctrStatCd] ?? c.ctrStatCd}</dd>
        <dt>보험기간</dt><dd>{c.startDate} ~ {c.endDate}</dd>
        <dt>총 보험료</dt><dd>{won(c.totalPremium)}</dd>
      </dl>
      {c.coverages?.length > 0 && (
        <div className="tbl"><table className="cv">
          <thead><tr><th>담보</th><th>가입금액</th><th className="num">보험료</th></tr></thead>
          <tbody>{c.coverages.map((x) => <tr key={x.cvrgCd}><td>{x.cvrgNm}</td><td>{amount(x.isrdAmt)}</td><td className="num">{won(x.prem)}</td></tr>)}</tbody>
        </table></div>
      )}
      {c.ctrStatCd === '10' && (
        <section className="pay">
          <h3>보험료 납입</h3>
          {va && <p>낸 금액 {won(va.paidTotal)} · 남은 금액 <b>{won(va.remaining)}</b></p>}
          {assigned ? (
            <div className="vacct">
              <span>{BANKS[va.account.bankCd] ?? va.account.bankCd}</span>
              <b>{va.account.vacctNo}</b>
              <span className="muted small">예금주 인슈어손해보험 · 남은 금액까지만 받습니다 (나누어 내셔도 됩니다)</span>
            </div>
          ) : (
            Number(va?.remaining ?? 1) > 0 && <button className="primary" onClick={issue} disabled={busy}>입금 계좌 받기</button>
          )}
        </section>
      )}
      {error && <p className="error">{error.message} <span className="code">{error.code}</span></p>}
    </>
  );
}
