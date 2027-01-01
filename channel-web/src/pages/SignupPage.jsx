import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api.js';
import { useSession } from '../session.jsx';

/** 가입: 1) 모의 휴대폰 본인인증 2) 아이디·비밀번호. 같은 사람(본인인증 연계정보)은 한 번만 가입한다. */
export default function SignupPage() {
  const { login } = useSession();
  const nav = useNavigate();
  const [step, setStep] = useState(1);
  const [idv, setIdv] = useState({ name: '', birthDate: '', phone: '' });
  const [ticket, setTicket] = useState(null);
  const [code, setCode] = useState('');
  const [acct, setAcct] = useState({ loginId: '', password: '', password2: '' });
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  const call = async (fn) => {
    setBusy(true); setError(null);
    try { await fn(); } catch (e) { setError(e); } finally { setBusy(false); }
  };
  const request = () => call(async () => { setTicket(await api('/api/idv/request', { method: 'POST', body: idv })); setCode(''); });
  const confirm = () => call(async () => { await api('/api/idv/confirm', { method: 'POST', body: { idvId: ticket.idvId, code } }); setStep(2); });
  const signup = () => call(async () => {
    if (acct.password !== acct.password2) throw new Error('비밀번호 확인이 맞지 않습니다.');
    await api('/api/customers/signup', { method: 'POST', body: { idvId: ticket.idvId, loginId: acct.loginId, password: acct.password } });
    await login(acct.loginId, acct.password);
    nav('/', { replace: true });
  });

  return (
    <div className="narrow">
      <h1>가입</h1>
      <ol className="steps"><li className={step === 1 ? 'on' : ''}>본인인증</li><li className={step === 2 ? 'on' : ''}>아이디 만들기</li></ol>
      {step === 1 && (
        <div className="form">
          <label>이름<input value={idv.name} onChange={(e) => setIdv({ ...idv, name: e.target.value })} autoComplete="name" /></label>
          <label>생년월일<input type="date" value={idv.birthDate} onChange={(e) => setIdv({ ...idv, birthDate: e.target.value })} /></label>
          <label>휴대폰 번호<input value={idv.phone} placeholder="010-0000-0000" inputMode="tel" onChange={(e) => setIdv({ ...idv, phone: e.target.value })} /></label>
          <button onClick={request} disabled={busy}>{ticket ? '인증번호 다시 받기' : '인증번호 받기'}</button>
          {ticket && (
            <>
              <p className="sim">모의 본인인증: 문자를 보내지 않습니다. 인증번호는 <b>{ticket.devCode}</b> 입니다. ({ticket.phoneMask}, 3분 안에 입력)</p>
              <label>인증번호<input value={code} inputMode="numeric" maxLength={6} onChange={(e) => setCode(e.target.value)} /></label>
              <button className="primary" onClick={confirm} disabled={busy || code.length !== 6}>확인</button>
            </>
          )}
        </div>
      )}
      {step === 2 && (
        <div className="form">
          <p className="ok">{idv.name}님 본인인증을 마쳤습니다. 30분 안에 가입을 마쳐 주세요.</p>
          <label>아이디<input value={acct.loginId} placeholder="영문 소문자로 시작, 4~20자" onChange={(e) => setAcct({ ...acct, loginId: e.target.value })} autoComplete="username" /></label>
          <label>비밀번호<input type="password" value={acct.password} placeholder="영문·숫자 섞어 10자 이상" onChange={(e) => setAcct({ ...acct, password: e.target.value })} autoComplete="new-password" /></label>
          <label>비밀번호 확인<input type="password" value={acct.password2} onChange={(e) => setAcct({ ...acct, password2: e.target.value })} autoComplete="new-password" /></label>
          <button className="primary" onClick={signup} disabled={busy}>가입하기</button>
        </div>
      )}
      {error && <p className="error">{error.message} {error.code && <span className="code">{error.code}</span>}</p>}
      <p className="muted">이미 가입하셨나요? <Link to="/login">로그인</Link></p>
    </div>
  );
}
