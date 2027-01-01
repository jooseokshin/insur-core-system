import { amount } from '../api.js';

const today = () => new Date(Date.now() + 9 * 3600 * 1000).toISOString().slice(0, 10);
export const addDays = (d, n) => {
  const t = new Date(d + 'T00:00:00Z');
  t.setUTCDate(t.getUTCDate() + n);
  return t.toISOString().slice(0, 10);
};
const addYear = (d) => {
  const t = new Date(d + 'T00:00:00Z');
  t.setUTCFullYear(t.getUTCFullYear() + 1);
  return t.toISOString().slice(0, 10);
};

/** 상품의 기본 입력값 (시작일 내일, 짧은 상품 7일 / 그 밖 1년, 필수 담보 최소 금액) */
export function defaultInput(view, params) {
  const p = view.product;
  const start = params?.get('startDate') || addDays(today(), 1);
  const short = p.maxTermDays != null && p.maxTermDays <= 90;
  const end = params?.get('endDate') || (short ? addDays(start, Math.min(7, p.maxTermDays)) : addYear(start));
  const coverages = {};
  p.coverages.forEach((c) => { coverages[c.cvrgCd] = { on: c.required, amt: c.minIsrdAmt }; });
  const rating = {};
  view.ratingFields.forEach((f) => { if (f.type === 'select') rating[f.key] = f.key === 'discountGrade' ? '3' : f.options[0].code; });
  return { startDate: start, endDate: end, coverages, rating, age: 35 };
}

/** 화면 입력 → 채널계 견적·청약 요청 */
export function toRequest(view, input, { withAge }) {
  const rating = { ...input.rating };
  if (withAge) {
    view.ratingFields.filter((f) => f.derivedFromBirth).forEach((f) => { rating[f.key] = Number(input.age); });
  }
  return {
    prdCd: view.product.prdCd,
    startDate: input.startDate,
    endDate: input.endDate,
    rating,
    coverages: view.product.coverages.filter((c) => input.coverages[c.cvrgCd]?.on)
      .map((c) => ({ cvrgCd: c.cvrgCd, isrdAmt: Number(input.coverages[c.cvrgCd].amt) })),
  };
}

/** 가입금액 고르기: 최소~최대 사이 몇 단계 */
function amountSteps(min, max) {
  const lo = Number(min), hi = Number(max);
  if (lo === hi) return [lo];
  const out = new Set([lo, hi]);
  [2, 3, 5, 10].forEach((k) => { if (lo * k < hi) out.add(lo * k); });
  return [...out].sort((a, b) => a - b);
}

export default function QuoteForm({ view, input, onChange, askAge }) {
  const p = view.product;
  const set = (patch) => onChange({ ...input, ...patch });
  const setRating = (k, v) => set({ rating: { ...input.rating, [k]: v } });
  const setCv = (code, patch) => set({ coverages: { ...input.coverages, [code]: { ...input.coverages[code], ...patch } } });

  return (
    <div className="form">
      <div className="row2">
        <label>보험 시작일<input type="date" value={input.startDate} min={addDays(today(), 1)} max={addDays(today(), 90)}
          onChange={(e) => set({ startDate: e.target.value })} /></label>
        <label>보험 종료일<input type="date" value={input.endDate} min={addDays(input.startDate, p.minTermDays ?? 1)}
          max={p.maxTermDays ? addDays(input.startDate, p.maxTermDays) : undefined} onChange={(e) => set({ endDate: e.target.value })} /></label>
      </div>
      <div className="row2">
        {view.ratingFields.map((f) => f.derivedFromBirth ? (
          askAge ? (
            <label key={f.key}>{f.label}<input type="number" min={f.min} max={f.max} value={input.age}
              onChange={(e) => set({ age: e.target.value })} /></label>
          ) : <p key={f.key} className="muted small">{f.label}: 가입하신 분의 생년월일로 계산합니다.</p>
        ) : (
          <label key={f.key}>{f.label}
            <select value={input.rating[f.key] ?? ''} onChange={(e) => setRating(f.key, e.target.value)}>
              {f.options.map((o) => <option key={o.code} value={o.code}>{o.name}</option>)}
            </select>
          </label>
        ))}
      </div>
      <div className="tbl"><table className="cv">
        <thead><tr><th></th><th>담보</th><th>가입금액</th><th>자기부담금</th></tr></thead>
        <tbody>
          {p.coverages.map((c) => (
            <tr key={c.cvrgCd} className={input.coverages[c.cvrgCd]?.on ? '' : 'off'}>
              <td><input type="checkbox" checked={!!input.coverages[c.cvrgCd]?.on} disabled={c.required}
                onChange={(e) => setCv(c.cvrgCd, { on: e.target.checked })} aria-label={c.cvrgNm} /></td>
              <td>{c.cvrgNm} <span className={'tag ' + (c.required ? 'req' : '')}>{c.required ? '필수' : '선택'}</span></td>
              <td>
                <select value={input.coverages[c.cvrgCd]?.amt} disabled={!input.coverages[c.cvrgCd]?.on}
                  onChange={(e) => setCv(c.cvrgCd, { amt: e.target.value })}>
                  {amountSteps(c.minIsrdAmt, c.maxIsrdAmt).map((a) => <option key={a} value={a}>{amount(a)}</option>)}
                </select>
              </td>
              <td>{Number(c.deductibleAmt) ? amount(c.deductibleAmt) : '없음'}</td>
            </tr>
          ))}
        </tbody>
      </table></div>
    </div>
  );
}

export function QuoteResult({ quote }) {
  if (!quote) return null;
  return (
    <div className="quote">
      <div className="tbl"><table className="cv">
        <thead><tr><th>담보</th><th>가입금액</th><th className="num">보험료</th></tr></thead>
        <tbody>
          {quote.quote.coverages.map((c) => (
            <tr key={c.cvrgCd}><td>{c.cvrgNm}</td><td>{amount(c.isrdAmt)}</td><td className="num">{Number(c.prem).toLocaleString('ko-KR')}원</td></tr>
          ))}
        </tbody>
      </table></div>
      <p className="total">{quote.request.startDate} ~ {quote.request.endDate} ({quote.quote.days}일) · 총 보험료 <b>{Number(quote.quote.totalPremium).toLocaleString('ko-KR')}원</b></p>
      <p className="muted small">다이렉트 할인이 반영된 금액입니다. 표본 요율로 계산한 개발용 값입니다.</p>
    </div>
  );
}
