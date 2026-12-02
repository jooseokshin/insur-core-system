import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, ENTRY, STAT, won } from '../api.js';

/** 내 계약: 앱과 홈페이지 어디서 가입했든 같은 고객이면 모두 보인다 (가입 경로는 표시만) */
export default function MyContractsPage() {
  const [list, setList] = useState(null);
  const [error, setError] = useState(null);
  useEffect(() => { api('/api/my/contracts').then(setList).catch(setError); }, []);
  return (
    <div className="pad">
      {error && <p className="error">{error.message}</p>}
      {!list && !error && <p className="muted">불러오는 중…</p>}
      {list?.length === 0 && <p className="muted">아직 가입한 계약이 없습니다. <Link to="/">상품 보기</Link></p>}
      <ul className="list">
        {list?.map((c) => (
          <li key={c.contractNo}>
            <Link to={'/my/' + encodeURIComponent(c.contractNo)} className="item">
              <span className="row">
                <span className={'badge s' + c.ctrStatCd}>{STAT[c.ctrStatCd] ?? c.ctrStatCd}</span>
                <span className="badge entry">{ENTRY[c.entryPath] ?? c.entryPath}</span>
              </span>
              <b>{c.prdNm}</b>
              <span className="muted small">{c.contractNo} · {c.startDate} ~ {c.endDate}</span>
              <span className="small">보험료 {won(c.totalPremium)}</span>
              <span className="chev" aria-hidden>›</span>
            </Link>
          </li>
        ))}
      </ul>
    </div>
  );
}
