import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useSession } from '../session.jsx';

export default function LoginPage() {
  const { login } = useSession();
  const nav = useNavigate();
  const [params] = useSearchParams();
  const [f, setF] = useState({ loginId: '', password: '' });
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const next = params.get('next');
  const safeNext = next && next.startsWith('/') && !next.startsWith('//') ? next : '/';

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true); setError(null);
    try {
      await login(f.loginId, f.password);
      nav(safeNext, { replace: true });
    } catch (err) { setError(err); } finally { setBusy(false); }
  };

  return (
    <div className="pad">
      <p className="muted">홈페이지와 같은 아이디로 로그인합니다.</p>
      <form className="form" onSubmit={submit}>
        <label>아이디<input value={f.loginId} onChange={(e) => setF({ ...f, loginId: e.target.value })} autoComplete="username" /></label>
        <label>비밀번호<input type="password" value={f.password} onChange={(e) => setF({ ...f, password: e.target.value })} autoComplete="current-password" /></label>
        <button className="primary" disabled={busy}>로그인</button>
      </form>
      {error && <p className="error">{error.message}</p>}
      <p className="muted">처음이신가요? <Link to="/signup">가입하기</Link></p>
    </div>
  );
}
