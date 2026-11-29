import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api.js';

export default function ProductsPage() {
  const [list, setList] = useState(null);
  const [error, setError] = useState(null);
  useEffect(() => { api('/api/products').then(setList).catch(setError); }, []);
  return (
    <>
      <section className="hero">
        <h1>필요한 보장만, 직접 고르고 바로 가입</h1>
        <p>보험료를 먼저 확인하고, 휴대폰 본인인증으로 가입합니다. 보험료는 계약마다 드리는 가상계좌로 냅니다.</p>
      </section>
      {error && <p className="error">{error.message}</p>}
      {!list && !error && <p className="muted">불러오는 중…</p>}
      <div className="cards">
        {list?.map((v) => (
          <Link key={v.product.prdCd} to={'/products/' + v.product.prdCd} className="card">
            <span className="cls">{v.className}</span>
            <h2>{v.product.prdNm}</h2>
            <p>{v.product.prdDesc}</p>
            <span className="go">보험료 확인 →</span>
          </Link>
        ))}
      </div>
    </>
  );
}
