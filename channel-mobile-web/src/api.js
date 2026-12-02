// 모바일 앱 서버 API. 쿠키·세션 없이 액세스 토큰을 Authorization 헤더로 보낸다.
// - 액세스 토큰(10분)은 메모리에만 둔다.
// - 리프레시 토큰은 다시 열어도 로그인이 유지되게 저장한다. 실제 앱은 iOS Keychain·Android Keystore 에 두고,
//   이 모바일 웹은 흉내만 내므로 localStorage 에 둔다 (스크립트 주입(XSS)이 있으면 읽힐 수 있다. 시연용).
// - 401(E-MOB-001)을 받으면 리프레시 토큰으로 한 번만 새 토큰을 받아 다시 보낸다. 갱신은 동시에 하나만 한다
//   (서버는 쓴 리프레시 토큰이 다시 오면 탈취로 보고 로그인을 끊기 때문이다).
export class ApiError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

const REFRESH_KEY = 'insur.mobile.refreshToken';
const DEVICE = 'mobile-web ' + (navigator.platform || 'browser');

let accessToken = null;
let refreshing = null;
const listeners = new Set();

/** 로그인 상태가 바뀌면 (토큰 갱신 실패로 끊긴 경우 포함) 알려 준다 */
export const onAuthChange = (fn) => { listeners.add(fn); return () => listeners.delete(fn); };
const notify = (customer) => listeners.forEach((fn) => fn(customer));

function storedRefresh() {
  try { return localStorage.getItem(REFRESH_KEY); } catch { return null; }
}
function store(pair) {
  accessToken = pair?.accessToken ?? null;
  try {
    if (pair?.refreshToken) localStorage.setItem(REFRESH_KEY, pair.refreshToken);
    else localStorage.removeItem(REFRESH_KEY);
  } catch { /* 저장이 막힌 브라우저: 이번 화면에서만 로그인 */ }
}

export const hasRefreshToken = () => !!storedRefresh();

async function raw(path, { method = 'GET', body, headers = {}, auth = true } = {}) {
  const h = { Accept: 'application/json', ...headers };
  if (body !== undefined) h['Content-Type'] = 'application/json';
  if (auth && accessToken) h.Authorization = 'Bearer ' + accessToken;
  try {
    return await fetch(path, { method, headers: h, credentials: 'omit', body: body === undefined ? undefined : JSON.stringify(body) });
  } catch {
    throw new ApiError(0, 'NETWORK', '서버에 연결하지 못했습니다. 잠시 뒤에 다시 해 주세요.');
  }
}

async function read(res) {
  if (res.status === 204) return null;
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = null; }
  if (!res.ok) throw new ApiError(res.status, data?.code ?? 'HTTP_' + res.status, data?.message ?? '요청을 처리하지 못했습니다.');
  return data;
}

/** 리프레시 토큰으로 새 토큰 쌍을 받는다. 실패하면 로그아웃 상태가 된다 */
export function refreshTokens() {
  refreshing ??= (async () => {
    const rt = storedRefresh();
    if (!rt) throw new ApiError(401, 'E-MOB-002', '로그인이 필요합니다.');
    try {
      const pair = await read(await raw('/api/auth/refresh', { method: 'POST', body: { refreshToken: rt, deviceName: DEVICE }, auth: false }));
      store(pair);
      notify(pair.customer);
      return pair;
    } catch (e) {
      if (e.status === 401) { store(null); notify(null); }
      throw e;
    }
  })().finally(() => { refreshing = null; });
  return refreshing;
}

export async function api(path, opts = {}) {
  let res = await raw(path, opts);
  if (res.status === 401 && opts.auth !== false && storedRefresh()) {
    const body = await res.clone().json().catch(() => null);
    if (body?.code === 'E-MOB-001') {
      await refreshTokens();
      res = await raw(path, opts);
    }
  }
  return read(res);
}

export async function login(loginId, password) {
  const pair = await read(await raw('/api/auth/token', { method: 'POST', body: { loginId, password, deviceName: DEVICE }, auth: false }));
  store(pair);
  notify(pair.customer);
  return pair.customer;
}

export async function logout() {
  const rt = storedRefresh();
  store(null);
  notify(null);
  if (rt) await raw('/api/auth/logout', { method: 'POST', body: { refreshToken: rt }, auth: false }).catch(() => {});
}

/** 시연용: 지금 액세스 토큰을 버려 다음 요청이 401 → 갱신을 거치게 한다 */
export const dropAccessToken = () => { accessToken = null; };
export const tokenInfo = () => {
  if (!accessToken) return null;
  try {
    const p = JSON.parse(atob(accessToken.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')));
    return { exp: p.exp, sid: p.sid };
  } catch { return null; }
};

export const won = (v) => (v == null ? '-' : Number(v).toLocaleString('ko-KR') + '원');
export const amount = (v) => {
  if (v == null) return '-';
  const n = Number(v);
  if (n >= 100000000 && n % 100000000 === 0) return n / 100000000 + '억원';
  if (n >= 10000 && n % 10000 === 0) return (n / 10000).toLocaleString('ko-KR') + '만원';
  return n.toLocaleString('ko-KR') + '원';
};
export const newKey = () => crypto.randomUUID?.() ?? Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, '0')).join('');

export const STAT = { '10': '보험료 납입 대기', '20': '유효', '30': '해지', '90': '청약 취소' };
export const ENTRY = { APP: '앱 가입', WEB: '홈페이지 가입' };
