import { useEffect, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { amount, api, newKey } from '../api.js';
import { useSession } from '../session.jsx';
import QuoteForm, { defaultInput, QuoteResult, toRequest } from '../components/QuoteForm.jsx';

/**
 * 청약. 계약자 = 피보험자 = 로그인한 본인. 나이는 생년월일로 서버가 계산한다.
 * 화면을 열 때 만든 Idempotency-Key 를 다시 보내도 써서, 두 번 눌러도 청약은 하나만 생긴다.
 */
export default function ApplyPage() {
  const [params] = useSearchParams();
  const prdCd = params.get('prdCd');
  const { me } = useSession();
  const nav = useNavigate();
  const [key] = useState(newKey);
  const [view, setView] = useState(null);
  const [input, setInput] = useState(null);
  const [quote, setQuote] = useState(null);
  const [explained, setExplained] = useState(false);
  const [consent, setConsent] = useState(false);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!prdCd) return;
    api('/api/products/' + encodeURIComponent(prdCd), { auth: false }).then((v) => { setView(v); setInput(defaultInput(v, params)); }).catch(setError);
  }, [prdCd]); // eslint-disable-line react-hooks/exhaustive-deps

  if (!prdCd) return <p className="pad">상품을 먼저 골라 주세요. <Link to="/">상품 보기</Link></p>;
  if (!view) return <div className="pad">{error ? <p className="error">{error.message}</p> : <p className="muted">불러오는 중…</p>}</div>;

  const p = view.product;
  const requote = async () => {
    setBusy(true); setError(null);
    try {
      // 견적 화면용: 나이를 넣지 않으면 서버가 거절하므로 청약 전 확인은 생년월일로 계산한 나이를 보낸다
      const age = ageAt(me.birthDate, input.startDate);
      setQuote(await api('/api/quote', { method: 'POST', body: toRequest(view, { ...input, age }, { withAge: true }), auth: false }));
    } catch (e) { setError(e); setQuote(null); } finally { setBusy(false); }
  };
  const submit = async () => {
    setBusy(true); setError(null);
    try {
      const body = { ...toRequest(view, input, { withAge: false }), explanationConfirmed: explained, creditInfoConsent: view.creditInfoConsentRequired ? consent : null };
      const r = await api('/api/applications', { method: 'POST', body, headers: { 'Idempotency-Key': key } });
      nav('/my/' + encodeURIComponent(r.contractNo) + '?new=1', { replace: true });
    } catch (e) { setError(e); } finally { setBusy(false); }
  };

  return (
    <div className="pad with-cta">
      <h2>{p.prdNm}</h2>
      <p className="muted">계약자와 보험 대상자는 모두 <b>{me.custNm}</b>님 본인입니다.</p>

      <p className="sub">1. 보장과 기간</p>
      <QuoteForm view={view} input={input} onChange={(i) => { setInput(i); setQuote(null); }} askAge={false} />
      <div className="actions"><button className="wide" onClick={requote} disabled={busy}>보험료 확인</button></div>
      <QuoteResult quote={quote} />

      <p className="sub">2. 꼭 알아 두실 내용</p>
      <ul className="notice">
        <li>보장: {p.coverages.filter((c) => input.coverages[c.cvrgCd]?.on).map((c) => `${c.cvrgNm} ${amount(input.coverages[c.cvrgCd].amt)}`).join(', ')}</li>
        <li>자기부담금이 있는 담보는 손해액에서 그 금액을 빼고 보상합니다: {p.coverages.filter((c) => Number(c.deductibleAmt)).map((c) => `${c.cvrgNm} ${amount(c.deductibleAmt)}`).join(', ') || '없음'}</li>
        <li>보험료를 다 내야 심사·승인 후 계약이 유효해집니다. 보험료는 계약마다 드리는 가상계좌로 냅니다.</li>
        <li>보험 시작일 전 사고와 고지하지 않은 사실로 생긴 손해는 보상하지 않을 수 있습니다. 자세한 내용은 약관을 확인해 주세요.</li>
        {view.creditInfoConsentRequired && <li>실손의료보험은 다른 보험사 가입 여부를 한국신용정보원에서 확인하고, 중복 가입이면 비율로 나누어 보상합니다.</li>}
      </ul>
      <label className="check"><input type="checkbox" checked={explained} onChange={(e) => setExplained(e.target.checked)} /> 상품 설명서와 위 내용을 읽고 이해했습니다.</label>
      {view.creditInfoConsentRequired && (
        <label className="check"><input type="checkbox" checked={consent} onChange={(e) => setConsent(e.target.checked)} /> 중복 가입 확인을 위한 신용정보 조회에 동의합니다. (필수)</label>
      )}

      {error && <p className="error">{error.message} <span className="code">{error.code}</span></p>}
      <div className="cta">
        <button className="primary" onClick={submit} disabled={busy || !explained || (view.creditInfoConsentRequired && !consent)}>
          {busy ? '처리 중…' : '청약하기'}
        </button>
      </div>
    </div>
  );
}

function ageAt(birth, date) {
  if (!birth) return 35;
  const [by, bm, bd] = birth.split('-').map(Number);
  const [y, m, d] = date.split('-').map(Number);
  return y - by - (m < bm || (m === bm && d < bd) ? 1 : 0);
}
