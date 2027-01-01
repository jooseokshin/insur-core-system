import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api.js';
import { useSession } from '../session.jsx';

export default function ProductsPage() {
  const { me } = useSession();
  const [list, setList] = useState(null);
  const [error, setError] = useState(null);
  useEffect(() => { api('/api/products', { auth: false }).then(setList).catch(setError); }, []);
  return (
    <div className="pad">
      <section className="hero">
        <p className="hello">{me ? `${me.custNm}님, 안녕하세요` : '필요한 보장만 골라 바로 가입'}</p>
        <p className="small">보험료를 먼저 확인하고, 휴대폰 본인인증으로 가입합니다. 보험료는 가상계좌로 냅니다.</p>
      </section>
      {error && <p className="error">{error.message}</p>}
      {!list && !error && <p className="muted">불러오는 중…</p>}
      <ul className="list">
        {list?.map((v) => (
          <li key={v.product.prdCd}>
            <Link to={'/products/' + v.product.prdCd} className="item">
              <span className="cls">{v.className}</span>
              <b>{v.product.prdNm}</b>
              <span className="muted small">{v.product.prdDesc}</span>
              <span className="chev" aria-hidden>›</span>
            </Link>
          </li>
        ))}
      </ul>
    </div>
  );
}
