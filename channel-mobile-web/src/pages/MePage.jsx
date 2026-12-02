import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { api, dropAccessToken, tokenInfo } from '../api.js';
import { useSession } from '../session.jsx';

/** 내 정보와 로그아웃. 앱 토큰 상태를 보여 주는 시연 칸이 있다 */
export default function MePage() {
  const { me, logout } = useSession();
  const nav = useNavigate();
  const [info, setInfo] = useState(tokenInfo());
  const [msg, setMsg] = useState(null);
  useEffect(() => { const t = setInterval(() => setInfo(tokenInfo()), 1000); return () => clearInterval(t); }, []);

  const left = info ? Math.max(0, info.exp - Math.floor(Date.now() / 1000)) : 0;
  const testRefresh = async () => {
    setMsg(null);
    dropAccessToken();
    try {
      await api('/api/me');
      setMsg('액세스 토큰 없이 요청 → 401 → 리프레시 토큰으로 새 토큰을 받아 다시 보냈습니다.');
    } catch (e) { setMsg(e.message); }
    setInfo(tokenInfo());
  };
  const out = async () => { await logout(); nav('/', { replace: true }); };

  return (
    <div className="pad">
      <dl className="kv">
        <dt>이름</dt><dd>{me.custNm}</dd>
        <dt>아이디</dt><dd>{me.loginId}</dd>
        <dt>생년월일</dt><dd>{me.birthDate}</dd>
        <dt>휴대폰</dt><dd>{me.phoneMask}</dd>
        <dt>고객번호</dt><dd>{me.custNo}</dd>
      </dl>
      <p className="sub">앱 로그인</p>
      <div className="form">
        <p className="small">액세스 토큰 남은 시간 <b>{info ? `${Math.floor(left / 60)}분 ${left % 60}초` : '없음 (다음 요청 때 새로 받음)'}</b></p>
        <p className="muted small">액세스 토큰은 10분, 리프레시 토큰은 쓸 때마다 바뀌고 로그인 후 최대 90일 유지됩니다.</p>
        <button onClick={testRefresh}>토큰 갱신 시험</button>
        {msg && <p className="ok small">{msg}</p>}
      </div>
      <div className="actions"><button className="wide danger" onClick={out}>로그아웃</button></div>
    </div>
  );
}
