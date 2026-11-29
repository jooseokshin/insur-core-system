import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../api.js';
import QuoteForm, { defaultInput, QuoteResult, toRequest } from '../components/QuoteForm.jsx';

export default function ProductPage() {
  const { prdCd } = useParams();
  const [view, setView] = useState(null);
  const [input, setInput] = useState(null);
  const [quote, setQuote] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    api('/api/products/' + encodeURIComponent(prdCd)).then((v) => { setView(v); setInput(defaultInput(v)); }).catch(setError);
  }, [prdCd]);

  const run = async () => {
    setBusy(true); setError(null);
    try {
      setQuote(await api('/api/quote', { method: 'POST', body: toRequest(view, input, { withAge: true }) }));
    } catch (e) { setError(e); setQuote(null); } finally { setBusy(false); }
  };

  if (!view) return error ? <p className="error">{error.message}</p> : <p className="muted">불러오는 중…</p>;
  const p = view.product;
  const q = new URLSearchParams({ prdCd: p.prdCd, startDate: input.startDate, endDate: input.endDate });
  return (
    <>
      <p className="crumb"><Link to="/">상품</Link> › {view.className}</p>
      <h1>{p.prdNm}</h1>
      <p>{p.prdDesc}</p>
      <h3>보험료 계산</h3>
      <QuoteForm view={view} input={input} onChange={(i) => { setInput(i); setQuote(null); }} askAge />
      <div className="actions">
        <button onClick={run} disabled={busy}>{busy ? '계산 중…' : '보험료 계산'}</button>
        {quote && <Link className="btn primary" to={'/apply?' + q}>이 조건으로 가입하기</Link>}
      </div>
      {error && <p className="error">{error.message} <span className="code">{error.code}</span></p>}
      <QuoteResult quote={quote} />
    </>
  );
}
