import { createContext, useCallback, useContext, useEffect, useState } from 'react';
import { api } from './api.js';

const Ctx = createContext(null);

export function SessionProvider({ children }) {
  const [me, setMe] = useState(undefined); // undefined: 확인 중, null: 로그인 안 함

  const refresh = useCallback(async () => {
    try {
      setMe(await api('/api/me'));
    } catch {
      setMe(null);
    }
  }, []);

  useEffect(() => { refresh(); }, [refresh]);

  const login = async (loginId, password) => {
    const m = await api('/api/auth/login', { method: 'POST', body: { loginId, password } });
    setMe(m);
    return m;
  };
  const logout = async () => {
    try { await api('/api/auth/logout', { method: 'POST' }); } finally { setMe(null); }
  };

  return <Ctx.Provider value={{ me, login, logout, refresh }}>{children}</Ctx.Provider>;
}

export const useSession = () => useContext(Ctx);
