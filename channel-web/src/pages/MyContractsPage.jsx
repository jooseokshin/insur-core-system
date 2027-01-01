import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, STAT, won } from '../api.js';

export default function MyContractsPage() {
  const [list, setList] = useState(null);
  const [error, setError] = useState(null);
  useEffect(() => { api('/api/my/contracts').then(setList).catch(setError); }, []);
  return (
    <>
      <h1>내 계약</h1>
      {error && <p className="error">{error.message}</p>}
      {list?.length === 0 && <p className="muted">아직 가입한 계약이 없습니다. <Link to="/">상품 보기</Link></p>}
      {list?.length > 0 && (
        <div className="tbl"><table className="cv">
          <thead><tr><th>증권번호</th><th>상품</th><th>기간</th><th>상태</th><th className="num">보험료</th></tr></thead>
          <tbody>
            {list.map((c) => (
              <tr key={c.contractNo}>
                <td><Link to={'/my/' + encodeURIComponent(c.contractNo)}>{c.contractNo}</Link></td>
                <td>{c.prdNm}</td><td>{c.startDate} ~ {c.endDate}</td><td>{STAT[c.ctrStatCd] ?? c.ctrStatCd}</td>
                <td className="num">{won(c.totalPremium)}</td>
              </tr>
            ))}
          </tbody>
        </table></div>
      )}
    </>
  );
}
