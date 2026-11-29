import { Link, Navigate, NavLink, Route, Routes, useLocation } from 'react-router-dom';
import { useSession } from './session.jsx';
import ProductsPage from './pages/ProductsPage.jsx';
import ProductPage from './pages/ProductPage.jsx';
import SignupPage from './pages/SignupPage.jsx';
import LoginPage from './pages/LoginPage.jsx';
import ApplyPage from './pages/ApplyPage.jsx';
import MyContractsPage from './pages/MyContractsPage.jsx';
import ContractPage from './pages/ContractPage.jsx';

function RequireLogin({ children }) {
  const { me } = useSession();
  const loc = useLocation();
  if (me === undefined) return <p className="muted">확인 중…</p>;
  if (me === null) return <Navigate to={'/login?next=' + encodeURIComponent(loc.pathname + loc.search)} replace />;
  return children;
}

export default function App() {
  const { me, logout } = useSession();
  return (
    <div className="shell">
      <header className="top">
        <Link to="/" className="brand">인슈어 <b>다이렉트</b></Link>
        <nav>
          <NavLink to="/" end>상품</NavLink>
          {me && <NavLink to="/my">내 계약</NavLink>}
          {me ? (
            <button className="link" onClick={logout}>{me.custNm}님 · 로그아웃</button>
          ) : (
            <>
              <NavLink to="/login">로그인</NavLink>
              <NavLink to="/signup">가입</NavLink>
            </>
          )}
        </nav>
      </header>
      <main>
        <Routes>
          <Route path="/" element={<ProductsPage />} />
          <Route path="/products/:prdCd" element={<ProductPage />} />
          <Route path="/signup" element={<SignupPage />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/apply" element={<RequireLogin><ApplyPage /></RequireLogin>} />
          <Route path="/my" element={<RequireLogin><MyContractsPage /></RequireLogin>} />
          <Route path="/my/:contractNo" element={<RequireLogin><ContractPage /></RequireLogin>} />
          <Route path="*" element={<p>없는 화면입니다. <Link to="/">처음으로</Link></p>} />
        </Routes>
      </main>
      <footer className="foot">
        개발용 모의 서비스입니다. 상품·요율은 표본 값이며 실제 판매 상품이 아니고, 본인인증은 문자를 보내지 않는 모의 인증입니다.
      </footer>
    </div>
  );
}
