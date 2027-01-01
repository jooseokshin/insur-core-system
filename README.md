# insur-core-system

손해보험 기간계 시스템입니다. 보험종목은 자동차, 화재, 운전자, 해외여행 네 가지입니다. 설계사, 심사, 계약관리, 관리자 같은 보험사 현업 직원이 청약 접수부터 수납, 승인, 배서, 해지, 갱신까지 처리합니다.

## 구성

```
브라우저 ──▶ web (nginx :8088)
              ├─ /          React 화면 (frontend/)
              ├─ /api/**  ─▶ core  (코어 백엔드 :8080)  계약·보험료·업무 API
              ├─ /auth/** ─▶ auth  (인증 서버 :8081)    OAuth 2.1 인가 서버·로그인 화면·사원 관리
              └─ /.well-known/** ─▶ auth               OAuth·OIDC 메타데이터
                                │                 │
                                └── PostgreSQL ───┘  public 스키마(코어), auth 스키마(인증)
```

| 모듈 | 위치 | 역할 |
|---|---|---|
| 코어 백엔드 | `src/` | 상품(주계약·특약), 청약, 계약 조회, 상태 변경, 수납, 배서, 갱신, 보험료 산출, 요율 관리, 사고 접수·손해사정·보험금 지급, 손해율 분석, 요율 영향 시뮬레이션, 업무 현황 API. 토큰을 발급하지 않고 검증만 합니다. |
| 인증 서버 | `auth-server/` | OAuth 2.1 인가 서버(인가 코드 + PKCE, OIDC). 사원 계정과 역할, 로그인 화면(5회 오류 잠금), 임시 비밀번호 변경, 토큰 발급(RS256), 사원 관리, 로그인 이력 |
| 현업 화면 | `frontend/` | React + Vite(JavaScript). 역할에 맞는 메뉴와 버튼만 보여 줍니다. |
| 채널계 | `channel/` | 다이렉트 웹 백엔드와 MCP 서버(`channel-app`, :8082), 모바일 앱 서버(`channel-mobile-app`, :8083). 고객·상품·청약 모듈을 두 앱이 같이 쓰고, 기간계는 같은 채널 토큰(ch-direct)으로 HTTP 만 부릅니다. MCP 도구는 모바일 앱 서버의 상품·견적 API 를 부릅니다. |
| 고객 화면 | `channel-web/` | 다이렉트 고객 사이트(React + Vite). 상품·견적, 모의 본인인증 가입, 청약, 내 계약과 가상계좌 안내 |
| 앱 화면 | `channel-mobile-web/` | 모바일 앱을 흉내 낸 휴대폰 폭 화면(React + Vite). 웹과 같은 계정으로 앱 토큰(액세스 + 리프레시) 로그인 |

데이터 접근은 MyBatis(SQL 매퍼) 구조입니다. SQL 은 모두 `src/main/resources/mapper/<업무>/XxxMapper.xml` 에 있고, 서비스는 같은 도메인의 `mapper` 패키지에 있는 매퍼 인터페이스(`@Mapper`)를 부릅니다(인증 서버도 같은 방식). 코어 패키지는 계층이 아니라 업무 도메인별(`contract`, `claim`, `premium` …)로 나뉘고, 각 도메인 안이 `controller` · `service` · `dto` · `domain` · `mapper` 로 나뉩니다. 스키마는 Flyway 마이그레이션이 관리합니다.

로그인은 OAuth 2.1 인가 코드 + PKCE 흐름입니다. 화면은 비밀번호를 받지 않고 인증 서버의 로그인 화면으로 보냈다가, 돌아온 인가 코드를 토큰으로 바꿉니다. 인증 서버는 토큰을 RS256 개인키로 서명하고, 코어는 인증 서버의 공개키(`/auth/oauth2/jwks`)로 검증합니다. 공유 비밀키가 없으므로 검증하는 서버가 늘어나도 토큰을 만들 수 있는 곳은 인증 서버 하나입니다.

채널계(다이렉트 홈페이지·앱, TM)는 사람이 아니라 시스템으로 붙습니다. 인증 서버에 등록한 채널 클라이언트가 비밀값으로 토큰을 받고(OAuth client credentials), 기간계는 그 토큰에 열어 둔 API(보험료 산출, 청약, 수납, 갱신, 계약 조회, 사고 접수)만 허용합니다. 채널은 자기 채널로 들어온 계약만 볼 수 있습니다. 판매채널(대면·다이렉트·TM)은 요청 바디가 아니라 토큰으로 정해 계약에 남기고, 채널별 할인 계수가 산출과 청약 검증에 똑같이 걸립니다.

```bash
# 개발용 채널 토큰 (인증 서버 local 프로필)
curl -u ch-direct:dev-only-channel-direct-secret-0123456789 -d grant_type=client_credentials http://127.0.0.1:8081/auth/oauth2/token
```

호출 제한은 두 단계입니다. nginx가 접속 IP별로 폭주만 막고(`E-CMN-011`), 코어가 사원별로 분당 한도를 셉니다(`E-CMN-010`, 기본 분당 300회, 손해율 같은 집계는 분당 20회). 값은 `application.properties`의 `app.rate-limit.*`에서 바꿉니다.

## 화면과 역할

| 메뉴 | 설계사 | 심사 | 계약관리 | 보상 | 관리자 |
|---|:-:|:-:|:-:|:-:|:-:|
| 업무 현황, 계약 조회, 상품 조회 | ● | ● | ● | ● | ● |
| 할 일함, 보험료 산출, 만기·갱신 대상 | ● | ● | ● | | ● |
| 청약 입력, 갱신 | ● | | | | ● |
| 승인, 청약 취소 | | ● | | | ● |
| 수납, 해지 | | | ● | | ● |
| 배서 | | ● | ● | | ● |
| 사고 접수, 접수 취소 | ● | | | ● | ● |
| 손해사정, 보험금 지급·면책 | | | | ● | ● (1천만원 초과 지급 승인) |
| 요율·계수·정책 조회 / 개정 | | 조회 | 조회 | | ● |
| 마일리지 특약 주행거리 등록·정산 | ● (본인 계약) | | ● | | ● |
| 손해율 분석 | | ● | | ● | ● |
| 요율 영향 시뮬레이션 | | ● | | | ● |
| 사원·권한 관리, 로그인 이력 | | | | | ● |

설계사는 본인이 접수한 계약만 볼 수 있습니다.

## 실행

### 개발 (각자 띄우기)

```bash
docker compose up -d                                  # PostgreSQL
SPRING_PROFILES_ACTIVE=local ./gradlew :bootRun       # 코어 :8080
SPRING_PROFILES_ACTIVE=local ./gradlew :auth-server:bootRun   # 인증 :8081 (개발용 계정 생성)
cd frontend && npm install && npm run dev             # 화면 :5173
```

http://127.0.0.1:5173 에서 아래 개발용 계정으로 로그인합니다(`localhost`로 열면 `127.0.0.1`로 옮겨 갑니다. 인증 서버가 돌아갈 주소로 `localhost`를 받지 않기 때문입니다). 비밀번호는 모두 `Insur!2026`이고, 인증 서버의 `local` 프로필에서만 만들어집니다.

| 사번 | 역할 |
|---|---|
| admin01 | 관리자 |
| agent01, agent02 | 설계사 |
| uw01 | 심사 |
| op01 | 계약관리 |
| clm01 | 보상 |

손해율 화면을 볼 만한 데이터가 필요하면 개발용 가상 데이터를 넣습니다. 네 보험종목의 계약(기본 3,000건, 2025~2026년), 다이렉트 채널 계약, 해지·수납·상태 이력, 사고와 보상 상태, 자동차 마일리지 특약이 같은 시드로 늘 똑같이 만들어집니다. 담보 구성은 상품표를, 보험료는 요율표를 그대로 읽어서 보험료 산출 API 와 같은 값이 나옵니다. 손해액은 목표 손해율(기본 70%)에 맞춰 만들므로 `DEV_DATA_TARGET_LR=0.95` 처럼 바꾸면 보험료가 모자란 상황을 만들어 요율 영향 시뮬레이션을 시험할 수 있습니다. 화재·운전자처럼 사고가 드문 종목은 3,000건에서는 사고가 몇 건뿐이라 손해율이 크게 흔들리니, 종목별 손해율을 볼 때는 `scripts/dev-data.sh 30000`(약 2분)으로 만드세요. 모든 계약번호가 `GEN-`으로 시작하고, 로컬 DB(`localhost`의 `insur_core_db`)가 아니면 실행을 거부합니다.

```bash
scripts/dev-data.sh [건수]     # 생성 (기본 3000건, 이미 있으면 먼저 --cleanup)
DEV_DATA_TARGET_LR=0.95 scripts/dev-data.sh   # 목표 손해율을 바꿔 생성
scripts/dev-data.sh --cleanup  # GEN- 데이터만 삭제
```

고객 사이트(채널계)도 볼 때:

```bash
SPRING_PROFILES_ACTIVE=local ./gradlew :channel:channel-app:bootRun   # 채널계 :8082 (기간계·인증 서버가 떠 있어야 함)
cd channel-web && npm install && npm run dev                        # 고객 화면 http://127.0.0.1:5174
SPRING_PROFILES_ACTIVE=local ./gradlew :channel:channel-mobile-app:bootRun   # 모바일 앱 서버 :8083 (MCP 도구도 이 서버를 부름)
cd channel-mobile-web && npm install && npm run dev                 # 앱 화면 http://127.0.0.1:5175
```

가입할 때 휴대폰 본인인증은 모의라 문자를 보내지 않고 화면에 인증번호를 보여 줍니다. 외부 AI 는 `http://127.0.0.1:8082/mcp`(Streamable HTTP)에 붙이면 상품 목록·설명·견적·가입 링크 도구를 씁니다. 도구는 모바일 앱 서버(:8083)를 거치므로 그 서버도 떠 있어야 합니다. 긴급 정지는 `curl -u channel-admin:dev-only-channel-admin -H 'Content-Type: application/json' -d '{"enabled":false,"reason":"점검"}' http://127.0.0.1:8082/admin/mcp/switch` 입니다.

### 컨테이너로 한 번에

```bash
AUTH_PROFILES=local CHANNEL_PROFILES=local docker compose --profile app up -d --build
```

http://127.0.0.1:8088 (현업 화면), http://127.0.0.1:8089 (고객 화면, MCP 는 `/mcp`), http://127.0.0.1:8090 (앱 화면)으로 접속합니다. `AUTH_PROFILES=local`을 빼면 개발용 계정 없이 뜹니다. 이때는 `AUTH_BOOTSTRAP_ADMIN_PASSWORD`로 첫 관리자(`admin`)를 만들고, 첫 로그인 때 인증 서버 화면에서 비밀번호를 바꿉니다.

운영처럼 띄울 때 정할 값:

| 환경변수 | 내용 |
|---|---|
| `AUTH_SIGNING_KEY` | 토큰 서명 개인키(RSA 2048비트 이상, PKCS#8 PEM 본문이나 파일 경로). 없으면 인증 서버가 뜰 때마다 새 키를 만들어 재기동하면 모두 다시 로그인해야 하고, 여러 대로 띄울 수 없습니다. `openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048` 로 만듭니다. |
| `AUTH_ISSUER` | 브라우저가 여는 주소(예: `https://core.insur.example`). 인증 서버와 코어에 같은 값을 줍니다. |
| `AUTH_WEB_REDIRECT_URIS`, `AUTH_WEB_POST_LOGOUT_URIS` | `<주소>/callback`, `<주소>/login` |
| `JWT_SECRET` | 비워 둡니다. 개발용 토큰(`scripts/dev-token.sh`)을 받을 때만 씁니다. |

PKCE 계산(`crypto.subtle`)은 HTTPS(또는 127.0.0.1)에서만 동작하므로 운영은 HTTPS로 엽니다.

### CI

GitHub Actions(`.github/workflows/ci.yml`)가 `main`·`develop`으로 푸시하거나 PR을 올릴 때마다 백엔드 테스트(PostgreSQL 서비스 컨테이너), 두 화면 빌드, Docker 이미지 빌드를 돌립니다.

### 테스트

```bash
docker compose up -d
./gradlew test        # 코어 + 인증 서버 + 채널계 (실제 DB 사용)
```

## 문서

- `CLAUDE.md`: 설정, 업무 규칙, 오류코드 등 개발 규약
- `docs/architecture.html`: 청약 처리 구조
- `docs/study/`: 자바 백엔드 학습 문서
- `docs/compliance/ai-mcp-regulatory-review.md`: AI·MCP 연계 전 규제 검토 (망분리, 금융분야 AI 가이드라인, AI 기본법)
- `docs/compliance/channel-mcp.md`: 채널계와 MCP 서버 (왜 채널계에 두었나, 도구 범위, 긴급 정지·감사·호출 제한, 모바일 앱 서버와 앱 토큰, MCP 가 모바일 서버를 거치는 구조의 대가)
