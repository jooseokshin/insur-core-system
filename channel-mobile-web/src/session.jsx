import { createContext, useContext, useEffect, useState } from 'react';
import { hasRefreshToken, login as apiLogin, logout as apiLogout, onAuthChange, refreshTokens } from './api.js';

const Ctx = createContext(null);

/** 앱을 열면 저장된 리프레시 토큰으로 로그인을 이어 간다 (앱의 자동 로그인과 같다) */
export function SessionProvider({ children }) {
  const [me, setMe] = useState(hasRefreshToken() ? undefined : null); // undefined: 확인 중, null: 로그인 안 함

  useEffect(() => {
    const off = onAuthChange(setMe);
    if (hasRefreshToken()) refreshTokens().catch(() => setMe(null));
    return off;
  }, []);

  const login = (loginId, password) => apiLogin(loginId, password);
  const logout = () => apiLogout();
  return <Ctx.Provider value={{ me, login, logout }}>{children}</Ctx.Provider>;
}

export const useSession = () => useContext(Ctx);
