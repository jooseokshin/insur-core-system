// 채널계 API. 세션 쿠키로 로그인하고, 상태를 바꾸는 요청에는 CSRF 토큰(쿠키 XSRF-TOKEN)을 헤더로 보낸다.
export class ApiError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

function csrfToken() {
  const m = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return m ? decodeURIComponent(m[1]) : null;
}

let csrfReady = null;
async function ensureCsrf() {
  if (csrfToken()) return;
  csrfReady ??= fetch('/api/csrf', { credentials: 'same-origin' }).finally(() => { csrfReady = null; });
  await csrfReady;
}

export async function api(path, { method = 'GET', body, headers = {} } = {}) {
  const h = { Accept: 'application/json', ...headers };
  if (method !== 'GET') {
    await ensureCsrf();
    h['X-XSRF-TOKEN'] = csrfToken() ?? '';
    if (body !== undefined) h['Content-Type'] = 'application/json';
  }
  let res;
  try {
    res = await fetch(path, { method, headers: h, credentials: 'same-origin', body: body === undefined ? undefined : JSON.stringify(body) });
  } catch {
    throw new ApiError(0, 'NETWORK', '서버에 연결하지 못했습니다. 잠시 뒤에 다시 해 주세요.');
  }
  if (res.status === 204) return null;
  const text = await res.text();
  const data = text ? safeJson(text) : null;
  if (!res.ok) {
    if (res.status === 401 && !data?.code) throw new ApiError(401, 'UNAUTHORIZED', '로그인이 필요합니다.');
    if (res.status === 403 && !data?.code) throw new ApiError(403, 'FORBIDDEN', '요청을 처리할 수 없습니다. 화면을 새로고침해 주세요.');
    throw new ApiError(res.status, data?.code ?? 'HTTP_' + res.status, data?.message ?? '요청을 처리하지 못했습니다.');
  }
  return data;
}

function safeJson(t) {
  try { return JSON.parse(t); } catch { return null; }
}

export const won = (v) => (v == null ? '-' : Number(v).toLocaleString('ko-KR') + '원');
export const amount = (v) => {
  if (v == null) return '-';
  const n = Number(v);
  if (n >= 100000000 && n % 100000000 === 0) return n / 100000000 + '억원';
  if (n >= 10000 && n % 10000 === 0) return (n / 10000).toLocaleString('ko-KR') + '만원';
  return n.toLocaleString('ko-KR') + '원';
};
export const newKey = () => crypto.randomUUID?.() ?? Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, '0')).join('');

export const STAT = { '10': '청약 (보험료 납입 대기)', '20': '유효', '30': '해지', '90': '청약 취소' };
