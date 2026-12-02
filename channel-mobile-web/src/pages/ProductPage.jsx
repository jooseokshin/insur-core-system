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
    api('/api/products/' + encodeURIComponent(prdCd), { auth: false }).then((v) => { setView(v); setInput(defaultInput(v)); }).catch(setError);
  }, [prdCd]);

  const run = async () => {
    setBusy(true); setError(null);
    try {
      setQuote(await api('/api/quote', { method: 'POST', body: toRequest(view, input, { withAge: true }), auth: false }));
    } catch (e) { setError(e); setQuote(null); } finally { setBusy(false); }
  };

  if (!view) return <div className="pad">{error ? <p className="error">{error.message}</p> : <p className="muted">불러오는 중…</p>}</div>;
  const p = view.product;
  const q = new URLSearchParams({ prdCd: p.prdCd, startDate: input.startDate, endDate: input.endDate });
  return (
    <div className="pad with-cta">
      <span className="cls">{view.className}</span>
      <h2>{p.prdNm}</h2>
      <p className="muted">{p.prdDesc}</p>
      <QuoteForm view={view} input={input} onChange={(i) => { setInput(i); setQuote(null); }} askAge />
      {error && <p className="error">{error.message} <span className="code">{error.code}</span></p>}
      <QuoteResult quote={quote} />
      <div className="cta">
        {quote ? <Link className="btn primary" to={'/apply?' + q}>이 조건으로 가입하기</Link>
          : <button className="primary" onClick={run} disabled={busy}>{busy ? '계산 중…' : '보험료 계산'}</button>}
      </div>
    </div>
  );
}
