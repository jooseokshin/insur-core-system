import { Link, Navigate, NavLink, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { useSession } from './session.jsx';
import ProductsPage from './pages/ProductsPage.jsx';
import ProductPage from './pages/ProductPage.jsx';
import SignupPage from './pages/SignupPage.jsx';
import LoginPage from './pages/LoginPage.jsx';
import ApplyPage from './pages/ApplyPage.jsx';
import MyContractsPage from './pages/MyContractsPage.jsx';
import ContractPage from './pages/ContractPage.jsx';
import MePage from './pages/MePage.jsx';

function RequireLogin({ children }) {
  const { me } = useSession();
  const loc = useLocation();
  if (me === undefined) return <p className="muted pad">로그인 확인 중…</p>;
  if (me === null) return <Navigate to={'/login?next=' + encodeURIComponent(loc.pathname + loc.search)} replace />;
  return children;
}

const TITLES = [
  [/^\/$/, '인슈어 다이렉트'],
  [/^\/products\//, '보험료 계산'],
  [/^\/apply/, '가입하기'],
  [/^\/my\/.+/, '계약 상세'],
  [/^\/my$/, '내 계약'],
  [/^\/me$/, '내 정보'],
  [/^\/login/, '로그인'],
  [/^\/signup/, '가입'],
];

function AppBar() {
  const loc = useLocation();
  const nav = useNavigate();
  const title = TITLES.find(([re]) => re.test(loc.pathname))?.[1] ?? '인슈어 다이렉트';
  const root = ['/', '/my', '/me'].includes(loc.pathname);
  return (
    <header className="appbar">
      {root ? <span className="logo" aria-hidden>◆</span> : (
        <button className="back" onClick={() => (window.history.length > 1 ? nav(-1) : nav('/'))} aria-label="뒤로">‹</button>
      )}
      <h1>{title}</h1>
    </header>
  );
}

export default function App() {
  const { me } = useSession();
  return (
    <div className="device">
      <div className="app">
        <AppBar />
        <main className="screen">
          <Routes>
            <Route path="/" element={<ProductsPage />} />
            <Route path="/products/:prdCd" element={<ProductPage />} />
            <Route path="/signup" element={<SignupPage />} />
            <Route path="/login" element={<LoginPage />} />
            <Route path="/apply" element={<RequireLogin><ApplyPage /></RequireLogin>} />
            <Route path="/my" element={<RequireLogin><MyContractsPage /></RequireLogin>} />
            <Route path="/my/:contractNo" element={<RequireLogin><ContractPage /></RequireLogin>} />
            <Route path="/me" element={<RequireLogin><MePage /></RequireLogin>} />
            <Route path="*" element={<p className="pad">없는 화면입니다. <Link to="/">처음으로</Link></p>} />
          </Routes>
        </main>
        <nav className="tabs">
          <NavLink to="/" end><span className="ico">⌂</span>상품</NavLink>
          <NavLink to="/my"><span className="ico">▤</span>내 계약</NavLink>
          <NavLink to={me ? '/me' : '/login'}><span className="ico">◉</span>{me ? '내 정보' : '로그인'}</NavLink>
        </nav>
      </div>
    </div>
  );
}
