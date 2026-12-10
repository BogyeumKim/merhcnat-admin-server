# 웹 결제 비밀번호·카드 비밀번호 입력: 가상 키패드 + E2E 암호화 조사 (PG사 구축 관점)

> 작성일 2026-12-10 · **조사 문서이며 구현 대상이 아니다.** 키인 결제 자체가 보류 상태(카드 정보 전송 방식·PCI DSS 범위 미정)이므로 5~8절의 설계는 모두 **사용자 결정 전 제안**이다.
>
> 표기 규칙
> - **[확인]** 출처(문서 끝 목록 번호)로 확인한 사실
> - **[추론]** 공개 자료가 없어 구조·관례로 미루어 본 것 — 벤더·QSA·법무 확인 필요
> - **[제안]** 우리 쪽 설계 제안(결정 전)
> - **[미확인]** 찾아봤지만 원문을 확인하지 못한 것

---

## 요약 (결론·추천)

**전제(사용자 확인 2026-12-10)**: 우리 회사가 PG 이므로 "다른 PG 결제창으로 보내기"는 선택지가 아니다. 우리가 **결제창(호스팅 결제 페이지)과 그 안의 키패드를 직접 만들어 가맹점과 자사 사이트에 제공하는 쪽**이다.

1. **공개키는 누가 몇 개 갖는가** — 공개 분석 자료로 본 라온시큐어 TransKey/mTranskey 구조에서는 **서버(설치·라이선스 단위)마다 장기 RSA-2048 키쌍 1개**다. 개인키(`Private2048.key/.der`)는 서버의 라이선스 파일로 설치되고, 공개키(인증서)는 서블릿 `op=getPublicKey` 로 브라우저에 내려준다. **사용자별·거래별 키쌍이 아니다.** 요청마다 달라지는 것은 **브라우저가 세션마다 새로 만드는 16바이트 대칭 세션키**(RSA-OAEP 로 감싸 서버에 전달)와 서버가 주는 토큰·UUID·initTime 이다. 입력은 문자 대신 **키 좌표**를 SEED-CBC 로 암호화하고 HMAC-SHA256 을 붙인다 [확인: 6, 7 — 7 은 제3자 역분석 코드라 벤더 공식 문서 아님]. 서버 개인키가 유출되면 저장된 과거 트래픽도 풀린다(전방 비밀성 없음) [추론, 일반론 8].
   `__E2E_UNIQUE__`·`__KH_`·`__KI_`·`__KU_` 필드의 정확한 뜻은 공개 문서에서 찾지 못했다 [미확인]. 1.3절의 해석은 추론이다.
2. **규제**: 2015-02-03 시행 전자금융감독규정 개정에서 이용자 PC 의 보안 프로그램(가상키보드 포함) **설치 의무 조항이 삭제**됐다 [확인: 10, 11]. 현행 규정·시행세칙에서 웹 결제 비밀번호 입력에 가상 키패드를 의무화한 조문은 찾지 못했다 [미확인 — 법무 확인 필요]. 제32조는 **내부 사용자** 비밀번호 관리 조항이라 고객 입력과는 관계없다 [확인: 12].
3. **PCI**: 키패드 E2E 를 해도 우리(PG)는 PCI DSS 범위에서 빠지지 않는다. 복호화 키를 가진 쪽은 범위 안이다 [확인: 17]. 브라우저 JS 암호화는 PCI P2PE(검증된 하드웨어 기반)가 아니다 [확인·추론: 19]. PG 는 서비스 제공자이므로 결제창이 내려주는 스크립트에 **6.4.3(스크립트 인가·무결성·목록)·11.6.1(변경·변조 탐지)** 이 그대로 적용된다(2025-03-31 부터 의무) [확인: 14, 15, 16].
4. **추천** [제안]
   - **뼈대는 (C') "우리가 제공하는 호스팅 결제창"**: 가맹점·자사 사이트와 분리된 **별도 결제 오리진(CDE)** 에서만 키패드·카드 입력이 돈다. 가맹점·자사 사이트에는 **얇은 런처 SDK**(iframe/팝업/리다이렉트만 여는 코드)만 둔다. 카드번호·비밀번호는 런처·가맹점·지금의 가맹점 앱 서버(`/api/`)에 오지 않는다.
   - **키패드 모듈은 (A) 상용 모듈 PoC 먼저**: 감사·심사 친숙도, 네이티브 SDK, 자체 암호 설계 위험을 따져 우선 검토한다. 다만 **우리 CSP(`script-src 'self'`, Trusted Types)를 통과하는지가 통과 조건**이다. 통과하지 못하거나 비용이 맞지 않으면 (B) WebCrypto 자체 구현(거래별 임시 ECDH P-256 + HKDF + AES-GCM, 서버 무작위 배열, Redis GETDEL 일회용)을 외부 암호 검토 조건으로 진행한다.
   - **(D) TLS 만 쓰는 방식도 규제상 가능성은 있다**(의무 미확인). 글로벌 PSP 는 대부분 이렇게 한다. 하지만 국내 결제창의 사실상 표준·카드사 기대·키로거 위협 때문에 결제 비밀번호·카드 비밀번호 입력에는 키패드를 권한다.
   - **자사 사이트(Spring Boot Thymeleaf + Vite TS)** 는 가맹점과 **같은 런처**로 연다. 서버가 S2S 로 결제 세션을 먼저 만들고 페이지에는 짧은 `paymentSessionId` 만 넘긴다. 결과는 브라우저 값을 믿지 않고 서버가 S2S 로 확인한다. 런처는 Vite 번들(`script-src 'self'`)로 넣고 `frame-src` 에 결제 오리진 하나만 허용한다(6절).
5. **결정이 먼저 필요한 것**: 키인 결제·결제 비밀번호 상품 범위, 카드 비밀번호(앞 2자리)를 PCI 상 PIN/SAD 로 볼지(QSA), 카드사·VAN 전달 형식, 결제 오리진 분리·HSM 도입, 상용 모듈 구매 여부(9절).

---

## 1. 동작 원리

### 1.1 구성 요소 (TransKey/mTranskey 기준)
| 구성 | 역할 | 근거 |
|---|---|---|
| 브라우저 JS 모듈 | CA 인증서 확인, **세션키(seed) 생성·RSA 암호화**, 키보드 객체·배열 생성, 입력 좌표 암호화(`mtk.fillEncData`) | [확인: 6] |
| 서버 모듈(Java 서블릿) | `com.raonsecure.transkey.servlet.TranskeyServlet` → `/transkeyServlet`, `config.ini`·`transkey_license.ini` | [확인: 6] |
| 라이선스 파일 | `ca.crt`(라온 CA), `domain.inf`(허용 도메인), **`Private2048.key/.der`(서버 RSA 개인키)**, `Server2048` 인증서 | [확인: 6] |
| 서버 처리 | 사용자별 키보드 **이미지 생성**, 좌표 복호화, 무결성 검증 | [확인: 6] |

### 1.2 흐름 (역분석 클라이언트 7 + 세팅 매뉴얼 6)
1. `op=getToken` → `TK_requestToken`(요청 토큰)
2. `op=getPublicKey` → **서버 인증서(X.509)**. 역분석 코드는 응답이 비면 **코드에 박아 둔 인증서**로 대신한다. 서버 키가 장기 고정이라는 방증이다 [확인: 7 / 해석은 추론]
3. `op=getInitTime` → `initTime`(세션 시각 값, 평문에 섞어 재사용을 막는 용도로 보임 [추론])
4. `op=getKeyIndex` / `getDummy` / `allocation` → 키 배열 인덱스, **더미(빈칸) 위치** — **배열은 서버가 정하고**, 키보드 이미지도 서버가 그린다 [확인: 6, 7]
5. 브라우저가 `genSessionKey = random 16 bytes` 를 만들고 **서버 공개키로 RSA-OAEP 암호화** → `op=getKeyInfo`/`setSessionKey` 로 전달 [확인: 7]. `useSession=true` 면 세션키를 서버 HTTP 세션에 저장하고, `false` 면 입력 데이터와 함께 보낸다 [확인: 6]
6. 입력: 누른 키의 **(종류, x, y) 좌표 + initTime** 을 평문으로 만들고, **SEED-CBC(고정 IV `MobileTransKey10`)** 로 암호화한다. 전체에 `HMAC-SHA256(key = 세션키 hex)` 을 붙인다 [확인: 7]
7. 서버: 세션키 복호(RSA 개인키) → 좌표 복호(SEED) → **서버가 가진 배열 정보로 좌표 → 문자 매핑** → HMAC 무결성 확인 [확인: 6 / 세부는 추론]

### 1.3 "공개키는 누가 몇 개 갖는가" — 명확한 답
| 질문 | 답 | 근거 |
|---|---|---|
| 사용자별 키쌍? | **아니다** | [확인: 6, 7] |
| 세션·요청별 서버 키쌍? | **아니다.** 서버 키는 설치(라이선스·도메인) 단위로 고정이다 | [확인: 6 라이선스 파일 구성, 7 고정 인증서 폴백] |
| 서버별 1개? | **그렇다** — 서버 RSA-2048 1쌍(이중화 서버는 같은 라이선스 키를 복사해 쓰는 것으로 보임) | [확인: 6 / 복사는 추론] |
| JS 에 공개키 고정? | 서버에서 받아 오되 JS 에 폴백으로 박혀 있을 수 있다(사실상 같은 장기 키) | [확인: 7] |
| 요청마다 바뀌는 것 | **브라우저가 만드는 대칭 세션키**, 요청 토큰, transkeyUuid, initTime, 키 배열 | [확인: 6, 7] |
| 개인키 위치 | 서버 파일시스템의 라이선스 디렉터리(`WEB-INF/raon_config`) — HSM 연동 여부는 공개 자료 없음 | [확인: 6 / HSM 은 미확인] |

**함의 [추론]**: 장기 RSA 키 하나에 세션키를 감싸는 "전자 봉투" 구조라서 **전방 비밀성이 없다.** 개인키가 새면 기록해 둔 과거 암호문이 모두 풀린다(같은 구조의 위험을 다룬 국내 논문 [8]). 고정 IV CBC 는 같은 세션 안에서 같은 키를 누르면 같은 암호문이 나올 수 있다. 다만 initTime·좌표가 섞이고 세션키가 매번 바뀌어 실제 영향은 작아 보인다.

### 1.4 질문한 필드의 해석 (`__E2E_KEYPAD__=<hex>&__E2E_UNIQUE__=<id>&__KH_<id>=<hex>&__KI_<field>=<hex>&__KU_<id>=Y`)
공개 문서·코드에서 이 이름들의 정의는 찾지 못했다 [미확인]. 위 구조에 맞춘 해석이다 [추론].
| 필드 | 가장 그럴듯한 의미 | 확신도 |
|---|---|---|
| `__E2E_UNIQUE__` | 이 페이지·키패드 세션의 고유 ID(transkeyUuid 같은 것) — 서버 세션의 배열·세션키를 찾는 키, 재사용 방지 | 중 |
| `__E2E_KEYPAD__` | 서버 공개키로 감싼 **세션키**(encSessionKey) 또는 키패드 공통 메타 | 중 |
| `__KH_<id>` | 키패드 해시/배열 식별(Keypad Hash) — 입력에 쓴 배열·HMAC 확인용 | 중하 |
| `__KI_<field>` | 필드별 **암호화된 입력**(Key Input) — 좌표 암호문 | 중 |
| `__KU_<id>=Y` | 키패드 사용 여부 플래그(Keypad Used) — 서버가 평문 필드 대신 암호문을 쓰라고 알리는 표시 | 중하 |

### 1.5 더미 값 패턴 `ecpassword=111111`
원래 `<input>` 에는 **더미 값**(자릿수만 맞춘 `111111` 등)을 넣는다. 그래야 기존 폼 검증(필수·길이)이 통과하고 평문은 전송되지 않는다. 실제 값은 `__KI_*` 같은 숨은 필드의 암호문으로만 간다 [추론 — 업계 관례].
- 장점: 접근 로그·폼 로그·브라우저 자동완성에 실제 값이 남지 않는다.
- 위험: 서버가 복호화를 빠뜨리고 더미를 그대로 쓰는 버그(모두 `111111` 로 인증 시도 → 실패 횟수 소진·잠금)가 날 수 있다. 서버는 **키패드 사용 플래그가 있으면 평문 필드를 무시하고, 없으면 거부**해야 한다(평문 폴백 금지).

---

## 2. 위협 모델

| 위협 | 가상 키패드 + E2E 효과 | 설명 |
|---|---|---|
| 하드웨어·OS 수준 키로거 | **막음** | 키보드 이벤트가 없다 [확인: 1 일반론] |
| 화면 녹화·원격 제어 | **부분** | 배열이 매번 섞여도 화면과 클릭을 함께 녹화하면 복원된다. 마우스 궤적 추적으로 드러난다는 연구가 있다 [확인: 3]. 모바일 키패드 좌표 추론 연구 [확인: 4] |
| 서버·프록시·WAF·APM 로그 노출 | **막음(주요 효과)** | 본문에 암호문만 남는다. TLS 종단(LB·WAF) 뒤에서도 평문이 없다 |
| TLS 가로채기(사내 프록시·악성 루트 인증서) | **막음** | 앱 계층 암호화라 TLS 가 풀려도 평문이 없다 |
| 재전송(replay) | **설계에 달림** | 서버 세션·initTime·일회용 키패드 ID 로 막아야 한다. 같은 암호문 재제출은 서버가 소진 처리해야 막힌다 |
| XSS·악성 확장·공급망(같은 페이지 JS 변조) | **못 막음** | 같은 오리진 스크립트는 클릭 위치·키패드 이미지를 읽거나 가짜 키패드를 그린다. 대응책은 CSP·Trusted Types·SRI·6.4.3/11.6.1 이다 |
| 피싱(가짜 결제창) | **못 막음** | 브랜드·도메인 교육, 결제창 도메인 고정 |
| 크리덴셜 스터핑·무차별 대입 | **못 막음** | 실패 횟수·잠금·FDS 영역(우리 `AccountLockService` 같은 원자적 예약 패턴) |
| 서버 개인키 유출 | **치명적**(장기 키 구조) | 과거 트래픽까지 노출된다. 거래별 임시 키(5.3)로 완화한다 |
| 서버 내부자(CDE 안) | **못 막음** | 복호 지점이 서버라서 HSM·접근 통제·감사로 다룬다 |

**결론 [추론]**: 키패드 E2E 의 실질 가치는 ① 키로거 ② **TLS 종단 이후 구간의 로그·중간 장비 노출 방지** ③ 국내 결제창 사용자 기대·심사 관행이다. 웹 결제창에서 가장 큰 위협인 **스크립트 변조(Magecart 류)는 키패드가 아니라 CSP/SRI/변조 탐지로 막는다.**

---

## 3. 규제·PCI

### 3.1 국내 규정
| 항목 | 내용 | 표기 |
|---|---|---|
| 보안 프로그램 설치 의무 삭제 | 2014-11 금융위가 "개인방화벽, 백신, **가상키보드**와 같은 보안솔루션을 의무적으로 설치하도록 한 규정"의 삭제를 추진했다. 2015-02-03 부터 개정 감독규정이 적용돼 "보안 프로그램을 설치해야 한다는 조항도 삭제"됐다 | [확인: 10, 11] |
| 공인인증서 사용 의무 폐지 | 2015-03 | [확인: 13] |
| 전자자금이체 OTP·보안카드 의무 폐지(제34조) | 2016 개정, 금융사가 수단을 선택한다 | [확인: 13] |
| 제32조 | **내부 사용자** 비밀번호 관리(구성·변경 주기)라서 고객 결제 비밀번호 입력 방식과 무관하다. 2024 개정 예고에서 비밀번호 방식 특정 규정 삭제 방향 | [확인: 12, 22] |
| 현행 "가상 키패드 의무" 조문 | 찾지 못함 → **없을 가능성이 높으나 법무·금융보안원 확인 필요** | [미확인] |
| 최근 동향 | 2026-09 금융위가 PG 업권 보안 점검을 했다(외부 접점·가맹점 경유 침입 대응, **PG 보유 정보 최소화**, 카드정보 유출 시 카드사 공유·FDS). 2026-11 全금융권 보안체계 혁신방안 + 감독규정 개정 예고(IT 자산 관리 제14조, 취약점 분석·평가 연 2회 제37조의2 등). 키패드 언급은 없다 | [확인: 23, 24] |

### 3.2 PG 사업자 의무 (PG사로서 구축 관점)
| 항목 | 내용 | 표기 |
|---|---|---|
| 전자금융업 등록 | 전자금융거래법상 전자지급결제대행업(PG) 등록. 2016 개정 보도자료 기준 등록자본금 10억, 소규모(분기 거래 30억 이하) 3억. **현행 금액은 시행령 별표로 재확인** | [확인: 13 / 현행 미확인] |
| 감독규정 보안 요건 | 정보처리시스템 보호·취약점 분석평가(제37조의2)·전자금융기반시설·외부 접점 점검 등. 결제창 서버는 외부 접점이다 | [확인: 24 / 적용 해석은 추론] |
| 카드정보 저장 | 2014-10 여신금융협회 "적격 PG" 기준(2015-07 시행): 자기자본 400억 이상, 순부채비율 200% 이하, 배상 보험, 자체 FDS, 재해복구센터, **카드정보를 직접 수집·저장하면 PCI DSS 인증**, 3년 무사고. **현행 기준은 협회·카드사 계약 조건으로 재확인** | [확인: 20 / 현행 미확인] |
| 여신전문금융업법 | 제19조(가맹점 준수사항), 제24조의2(신용카드업자 등의 금지행위) 등. PG 의 카드정보 보유 범위 조문은 원문 확인이 필요하다 | [확인: 21 목차 / 본문 미확인] |
| 신용정보법·개인정보보호법 | 카드번호는 개인신용정보로 보호 대상이라고 보는 것이 통상 해석이다. 수집 최소화·암호화·접근 통제·파기 | [추론 — 법무 확인] |
| 카드사의 PG 평가 | 여신감독규정 개정 예고: 카드사가 PG 의 전자금융업자 여부·재무를 계약·갱신 때 평가하고 분기 점검 | [확인: 21] |

### 3.3 PCI DSS / PIN / P2PE / SSF
| 항목 | 내용 | 표기 |
|---|---|---|
| 서비스 제공자 레벨 | Visa: 연 30만 건 이상 = Level 1 → QSA 의 ROC/AOC | [확인: 25] |
| 암호화와 범위 | 암호화만으로 범위에서 빠지지 않는다. 암·복호화 시스템, 키 관리 시스템, 키와 같은 환경의 암호문은 범위 안이다. 복호화 못 하는 제3자만 예외(FAQ 1233) | [확인: 17] |
| 브라우저 JS 암호화 ≠ P2PE | 검증 P2PE 는 PCI 등재 장치(POI) 기반이다. 브라우저 페이지 암호화는 벤더가 "범위 축소"를 주장해도 P2PE 가 아니다 | [확인: 19 / PCI 공식 문구는 미확인] |
| 결제 페이지 스크립트 6.4.3 | 결제 페이지에서 실행되는 모든 스크립트의 **인가, 무결성 보장, 목록 + 사유** | [확인: 15, 16] |
| 11.6.1 | 결제 페이지의 **보안 관련 HTTP 헤더와 스크립트 내용**의 무단 변경 탐지·경보. 주기는 v4.0 원문상 "최소 주 1회 또는 TRA 로 정한 주기"로 알고 있으나 이번 조사에서 원문을 재확인하지 못했다 | [확인: 15, 16 / 주기 미확인] |
| 시행 시점 | 미래 시점 요건(6.4.3·11.6.1 포함) 2025-03-31 의무 | [확인: 14] |
| SAQ A(가맹점 측) | v4.0.1 SAQ A 에서 6.4.3·11.6.1 을 빼는 대신 "사이트가 스크립트 공격에 취약하지 않음" 자격 기준을 넣었다. FAQ 1588: iframe 을 넣는 가맹점은 ① 6.4.3·11.6.1 같은 기법 적용 또는 ② **PCI 준수 TPSP(=우리)로부터 해당 솔루션이 스크립트 공격을 막는다는 확인서**. **리다이렉트 방식에는 이 기준이 적용되지 않는다** | [확인: 14] |
| iframe 조건 | 카드 데이터 수집 관련 필드·요소가 **모두 iframe 안**에 있고 PCI 검증 TPSP 에서 직접 와야 SAQ A | [확인: 18] |
| SAQ A-EP | 가맹점 페이지가 결제 요소를 만들거나(직접 POST·JS 생성 폼) 전송에 영향을 주면 A-EP(요건 훨씬 많음). JS 가 iframe 을 생성하면 A-EP 가 될 수 있다는 PCI 행사 자료가 있다 | [확인: 26] |
| 카드 비밀번호 앞 2자리 | PCI 상 PIN/PIN 블록은 SAD 로 승인 후 저장 금지다. 국내 카드 비밀번호 2자리를 PIN 으로 볼지는 **QSA 판단**이다. PCI PIN 보안 요건은 PIN 변환·HSM 처리에 걸릴 수 있으나 브라우저 입력은 PTS 장치가 아니다 | [추론] |
| PCI SSF | 가맹점에 결제 소프트웨어를 판매·배포하면 Secure Software 표준 검토 대상이 될 수 있다. 호스팅 결제창은 우리 DSS 범위에서 다룬다 | [추론] |

**PG 관점 결론 [추론]**: 가맹점에게는 "iframe/리다이렉트 결제창 → SAQ A" 를 주는 것이 상품 경쟁력이다. 그러려면 우리는 **결제창 오리진 전체(키패드 JS 포함)를 6.4.3/11.6.1 로 관리**하고, 가맹점에 FAQ 1588 의 확인서를 줄 수 있어야 한다. 우리 자사 사이트도 결제창을 품는 "부모 페이지" 이므로 같은 기준으로 관리하는 것이 안전하다.

---

## 4. 선택지 비교

| | (A) 상용 키패드 모듈 구매 | (B) WebCrypto 자체 구현 | (C') 우리가 호스팅 결제창 제공 (PG 뼈대) | (D) 키패드 없이 TLS + 서버 통제 |
|---|---|---|---|---|
| 성격 | 키패드 구현 방법 | 키패드 구현 방법 | **배포 구조**(A/B/D 를 담는 틀) | 키패드 구현 안 함 |
| 형태 | JS + Java 서블릿/SDK + 라이선스 키, 모바일 네이티브 SDK [확인: 6, 2] | 우리 JS + 우리 Java, HSM/KMS | 별도 결제 오리진 + 런처 SDK + S2S API | 일반 `<input type=password inputmode=numeric>` |
| 키 구조 | 서버 장기 RSA 1쌍 + 클라 세션키(관찰 사례) | 거래별 임시 ECDH 가능(전방 비밀성) | — | TLS 만 |
| 우리 CSP·Trusted Types 호환 | **불확실** — 동적 DOM·innerHTML·인라인 핸들러·eval 사용 여부 미공개 → PoC 필수 [추론] | 처음부터 맞춰 만든다 | 결제 오리진은 독자 CSP | 문제없음 |
| WebView·앱 | 네이티브 SDK 별도 판매(mTranskey) [확인: 2] | 앱은 네이티브 키패드 별도 구현 | 앱은 결제창을 WebView/인앱 브라우저로 | 동일 |
| 키로거·로그 노출 방어 | 예 | 예 | — | 키로거 못 막음, 로그는 마스킹 규율로 |
| 감사·심사 설명 | 쉬움(시장 표준, 다수 금융사 사용) | 어려움(자체 암호 설계 검증 필요) | 필수 | 가능하나 국내 관행과 다름 |
| 비용·일정 | 라이선스·유지보수 비용, 벤더 일정 종속 | 개발 + 외부 암호·모의해킹 검토 | 큰 구축(하지만 PG 라면 어차피 필요) | 최소 |
| 주요 위험 | 블랙박스 코드를 6.4.3 목록에 올려야 함, 업데이트 주기, 고정 키 | **자체 암호(roll-your-own)** 실수: nonce 재사용, AAD 누락, 오라클 오류, 타이밍, 배열 편향 | CDE 분리 실패 시 범위 확산 | 시장·카드사 기대 미충족 가능 |

**추천 [제안]**: **C' 를 뼈대로 하고, 키패드는 A 를 PoC 로 먼저 평가하고 B 는 대안으로 둔다.** D 의 통제(TLS 1.2+, 로그 마스킹, 실패 횟수, FDS)는 어느 경우든 기본으로 깐다.
- A 를 먼저 보는 이유: 국내 결제창 관행·심사 친숙도, 모바일 네이티브 SDK, 암호 설계 책임 분산.
- A 를 그만두는 조건: Trusted Types/`script-src 'self'` 위반, 서버 SDK 가 HTTP 세션(스티키) 전제라 무상태·다중 인스턴스 구조와 맞지 않음, HSM 연동 불가, 비용.
- B 를 하게 되면: 외부 암호 리뷰 + 모의해킹 + 표준 구성(ECDH/HKDF/AES-GCM)만 사용, 자체 알고리즘 금지.

---

## 5. PG사로서 구축 방안

### 5.1 국내 PG 결제창은 어떻게 생겼나 (공개 문서 범위)
| PG | 공개 문서로 확인한 형태 | 표기 |
|---|---|---|
| 토스페이먼츠 | SDK 초기화(clientKey) → `requestPayment()` 로 **토스가 호스팅하는 결제창**(`flowMode: DEFAULT`) 또는 앱카드·간편결제 직접 창(`DIRECT`) → `successUrl`/`failUrl` 로 리다이렉트(paymentKey·orderId·amount) → 가맹점이 금액 확인 후 **시크릿 키로 승인 API 호출**. 결제위젯은 SDK 가 위젯을 렌더링 | [확인: 27, 28] |
| KG이니시스 | PC 는 `INIStdPay.js`(stdpay 도메인), 모바일은 form POST — 제3자 플러그인 문서 | [확인(2차 자료): 29] |
| NHN KCP·나이스페이 | 공식 공개 문서에서 키패드 관련 내용은 찾지 못함 | [미확인] |
| 공통 패턴 | **인증(결제창) → 승인(가맹점 서버 S2S)** 2단계. 카드 입력 UI 는 PG 가 제공하고 가맹점은 바꿀 수 없다 | [확인: 27 / 30 은 2차 자료] |
| 결제창 안 키패드 | 각 PG 결제창이 어떤 키패드 모듈을 쓰는지는 공개 문서에 없다 | [미확인] |

### 5.2 목표 아키텍처 [제안]
```
[가맹점 사이트 / 자사 Thymeleaf 사이트 / 앱]
   │ ① S2S: 결제 세션 생성 (가맹점 시크릿 키)  ─────────────►  [결제 API (CDE 밖 또는 경계)]
   │ ② 페이지에는 paymentSessionId 만
   │ ③ 런처 SDK 가 결제 오리진을 iframe/팝업/리다이렉트로 연다
   ▼
[결제 오리진 pay.example.com — CDE]  ← 가맹점·자사·현재 /web /api 와 다른 오리진·다른 배포·다른 네트워크 구역
   ├─ 결제창 SPA (정적, 해시 파일명, CSP·TT, frame-ancestors = 세션의 가맹점 오리진)
   ├─ 키패드 서비스: 배열 생성, 키패드 이미지, 임시 키, Redis(CDE 전용) TTL+GETDEL
   ├─ 복호화·PIN/카드 처리 (HSM, 메모리에서 즉시 사용 후 폐기)
   ├─ 토큰화 서비스: PAN → 토큰 (가맹점·자사 API 는 토큰·마스킹 값만)
   └─ 카드사/VAN 연동 (카드사 규격 암호화)
   │ ④ 결과: postMessage(상태만) + 리다이렉트 returnUrl
   ▼
[가맹점/자사 서버] ⑤ S2S 승인·조회 API 로 결과 확정 (브라우저 결과 불신)
```
- **CDE 격리**: 결제 오리진은 지금 저장소의 가맹점 앱 API(`/api/`)·웹(`/web/`)과 **코드·배포·DB·Redis·로그 파이프라인을 분리**한다. 지금 서버는 PAN·비밀번호를 받지 않는 상태를 유지한다(범위 밖 유지) [제안].
- **토큰화**: 카드 저장이 필요하면(빌링키) CDE 안에서만 토큰을 만들고 밖에는 토큰과 끝 4자리만 내보낸다. 저장 자격(3.2 카드정보 저장 요건) 확인 전에는 **저장하지 않는다** [제안].
- **스크립트 무결성(6.4.3/11.6.1)**: 결제창은 1st-party 스크립트만 쓴다(외부 분석·광고 태그 금지). 해시 파일명 + SRI + CSP `script-src 'self'` + `require-trusted-types-for 'script'`. 배포 산출물의 스크립트 목록·해시를 승인 목록으로 관리한다. 운영에서는 CSP report + 주기적 수집기(헤드리스 브라우저로 결제창을 받아 스크립트·헤더 해시를 비교)로 변경을 탐지하고 경보한다. 상용 Client-side 보호 서비스(Report URI, Jscrambler 등) 도입도 선택지다 [제안, 일반: 15, 16].
- **키 관리**: HSM(또는 PCI 인증 클라우드 HSM/결제 암호 서비스)에 KEK·장기 키를 두고, 거래별 임시 키는 KEK 로 감싸 둔다. 키 교체·이중 통제·분할 지식은 DSS 3.6/3.7 [추론].
- **감사 로그**: 키패드 발급·소진·복호 성공/실패·만료를 이벤트로 남기되 암호문·배열·평문은 남기지 않는다. 지금 서버의 `AUTH_AUDIT` 형식(event·result·해시 앞 8자)을 재사용할 수 있다 [제안].

### 5.3 키패드 모듈 구매 vs 구축 (PG 관점)
| 기준 | 구매(A) | 구축(B) |
|---|---|---|
| 초기 일정 | 짧음(연동) | 김(설계·개발·외부 검토) |
| 심사·카드사 설명 | 시장 표준이라 수월 [추론] | 설계서·검토 보고서 필요 |
| 6.4.3 목록·무결성 | 벤더 JS 를 버전 고정·자체 호스팅·SRI 로 관리해야 함. 업데이트마다 승인 절차 | 우리 빌드 산출물이라 관리 쉬움 |
| CSP/Trusted Types | **PoC 확인 전 불명** | 처음부터 호환 |
| 서버 구조 | 서블릿·HTTP 세션 전제 가능성 → 다중 인스턴스 스티키 필요 여부 확인 [추론: 6 의 useSession] | Redis 무상태 설계 |
| 키 구조 | 서버 장기 RSA(전방 비밀성 없음) [확인·추론: 1.3] | 거래별 임시 키 가능 |
| 모바일 | 네이티브 SDK 있음 [확인: 2] | 별도 구현 |
| 비용 | 라이선스(도메인·서버 단위로 보임 [추론: 6 domain.inf]) + 유지보수 | 인건비 + 외부 검토 |

### 5.4 단계별 로드맵 [제안]
| 단계 | 내용 | 끝나는 조건 |
|---|---|---|
| 0. 결정 | 상품 범위(키인·결제 비밀번호·간편결제), 카드 비밀번호 PCI 분류(QSA), 카드사·VAN 규격, 카드정보 저장 여부 | 9절 결정 목록 확정 |
| 1. 기반 | 결제 오리진·네트워크 분리, HSM, CDE 전용 Redis·로그, 결제 세션 S2S API, 런처 SDK(리다이렉트만) | QSA 사전 범위 검토 |
| 2. 키패드 PoC | 상용 2~3종 CSP/TT·다중 인스턴스·HSM·WebView 시험 vs 자체 구현 프로토타입 | 구매/구축 결정 |
| 3. 결제창 | 키패드 + 입력 화면, 6.4.3 목록·SRI·변경 탐지, 감사 로그 | 내부 모의해킹 |
| 4. 연결 | 자사 사이트(Thymeleaf) → 가맹점 SDK(iframe/팝업) → 앱(WebView/네이티브) | 금융보안원·외부 모의해킹, PCI ROC |

---

## 6. 자사 사이트(Spring Boot Thymeleaf + Vite TS)에서 여는 방법

### 6.1 세 가지 연결 형태
| | (1) 결제 오리진의 SDK 를 `<script src>` 로 로드 | (2) SDK 를 npm 패키지로 Vite 번들에 포함 | (3) **얇은 런처만** + 키패드는 호스팅 결제창에서 |
|---|---|---|---|
| 형태 | `<script src="https://pay.example.com/sdk/v1.4.2/checkout.js" integrity="sha384-…" crossorigin="anonymous">` → `PaymentSDK.open({...})` | `import { openCheckout } from '@our-pg/checkout'` 가 자사 번들에 들어감 | 런처는 (1)/(2) 어느 방식이든 되고, **입력·키패드·암호화는 결제 오리진 페이지에서만** |
| CSP | `script-src 'self' https://pay.example.com` (+ `frame-src`) | `script-src 'self'` 유지 | (2) 로 넣으면 `script-src 'self'` + `frame-src https://pay.example.com` |
| 무결성(SRI·11.6.1) | 버전 고정 URL + SRI 로 고정. SDK 가 바뀌면 SRI 값도 바꿔야 함 | 자사 빌드 해시에 포함 — 자사 사이트 변경 관리로 묶임 | 런처는 민감 로직이 없어 변경 위험이 작다 |
| 키패드 코드 위치 | SDK 가 부모 페이지에서 키패드를 그리면 **자사 페이지가 결제 페이지**가 된다(범위 확대) | 같음 — 키패드 코드가 CDE 밖 오리진에서 실행됨 | **CDE 오리진 안에만** 있음 |
| PCI 자세 | A-EP 류(부모 페이지가 결제 요소에 영향) [추론: 26] | A-EP 류 [추론] | **SAQ A 류**(모든 입력 요소가 iframe 안 또는 리다이렉트) [확인: 14, 18] |

**왜 (3)이 낫나**: 키패드 배열·공개키·암호화 코드가 자사·가맹점 페이지 DOM 에 없으면 그 페이지의 XSS·서드파티 스크립트가 키패드를 직접 건드릴 수 없다(같은 오리진 정책). 6.4.3/11.6.1 의 엄격한 관리도 결제 오리진 한 곳에 모인다. 가맹점과 자사 사이트가 **같은 런처·같은 결제창**을 쓰면 시험·심사 대상이 하나다.

**권장 형태 [제안]**: 자사 사이트는 **(3) + 런처를 (2) npm 번들로**(`script-src 'self'` 유지, 런처는 결제 오리진 URL 만 아는 수십 줄 코드). 가맹점에는 같은 런처를 (1) 버전 고정 URL + SRI 로 배포한다. 열기 방식은 1단계에 **리다이렉트**(부모 페이지 스크립트 기준 미적용 [확인: 14], 가장 단순), 2단계에 iframe 모달(UX).

### 6.2 흐름
1. 사용자가 주문 페이지 진입 → **자사 서버가 결제 API 에 S2S 로 결제 세션 생성**(주문 ID·금액·returnUrl·허용 부모 오리진). 응답 `paymentSessionId`(불투명, 10~15분 TTL).
2. Thymeleaf 는 `paymentSessionId` 만 `data-*` 속성으로 넣는다. **시크릿 키·금액 서명·고객 정보는 넣지 않는다.**
3. 런처가 `https://pay.example.com/checkout?sid=…` 를 iframe/팝업/리다이렉트로 연다. 결제 오리진은 sid 로 세션을 찾고, `Content-Security-Policy: frame-ancestors <세션의 부모 오리진>` 을 응답마다 동적으로 붙인다.
4. 결제창 안에서 키패드 입력 → 암호화 → 결제 오리진 서버에서 복호·인증.
5. 결과: iframe/팝업은 `postMessage({type:'checkout.result', sid, status})` 로 **상태만** 보낸다. 리다이렉트는 `returnUrl?sid=…` 로 돌아온다.
6. **자사 서버가 S2S 조회/승인 API 로 확정**(주문 ID·금액 대조). 브라우저가 준 status 는 화면 전환용일 뿐이다.

### 6.3 세부 규칙
- **CSRF**: 결제 세션 생성은 자사 서버의 POST(Spring Security CSRF 기본 켜짐)에서 한다. Thymeleaf `th:action` 폼은 `_csrf` 숨은 필드를 자동으로 넣는다. fetch 로 부르면 `<meta name="_csrf">` 값을 헤더(`X-CSRF-TOKEN`)로 보낸다. returnUrl GET 핸들러는 상태를 바꾸지 않고, 확정은 서버의 S2S 조회로만 한다.
- **CSP nonce**: 인라인 초기화가 필요 없게 설계한다(`data-*` + 외부 모듈). 불가피하면 요청마다 nonce 를 만드는 필터(Spring Security 에는 nonce 생성 기능이 기본으로 없다 [추론])가 `script-src 'nonce-…'` 헤더와 request attribute 를 넣고, 템플릿에서 `<script th:attr="nonce=${cspNonce}">` 로 쓴다.
- **postMessage**: 받을 때 `event.origin === 'https://pay.example.com'` **정확히 일치** + `event.source === iframe.contentWindow` 확인, 메시지 스키마 검사, sid 일치 확인. 보낼 때 `targetOrigin` 에 `'*'` 를 쓰지 않는다. 메시지에 카드·비밀번호·토큰 정보를 넣지 않는다.
- **팝업**: `window.open` 결과 창의 `opener` 를 결제 오리진 쪽에서 신뢰하지 않는다. 결과 전달은 postMessage(origin 고정) 또는 리다이렉트만 쓴다.
- **Vite**: `build.manifest: true` → Spring 이 `.vite/manifest.json` 을 읽어 엔트리 → 해시 파일명을 Thymeleaf 에 넣는다(Vite 백엔드 연동 방식). 인라인 스크립트를 만들지 않도록 `import 'vite/modulepreload-polyfill'` 을 엔트리에 두고, `build.assetsInlineLimit: 0` 으로 `data:` URI 를 막는다(`img-src` 단순화). SRI 는 빌드 플러그인이나 빌드 후 스크립트로 manifest 에 해시를 덧붙여 `integrity` 로 출력한다(플러그인 선택은 확인 필요). 개발 서버(HMR)는 CSP 가 달라지므로 local 프로필에서만 완화한다.

### 6.4 최소 코드 스케치 [제안 — 실제 구현 아님]

**Thymeleaf (`checkout.html`)**
```html
<!DOCTYPE html>
<html xmlns:th="http://www.thymeleaf.org" lang="ko">
<head>
  <meta charset="UTF-8">
  <meta name="_csrf" th:content="${_csrf.token}">
  <meta name="_csrf_header" th:content="${_csrf.headerName}">
  <script type="module"
          th:src="${assets.src('src/checkout/main.ts')}"
          th:attr="integrity=${assets.integrity('src/checkout/main.ts')}"
          crossorigin="anonymous"></script>
</head>
<body>
  <!-- 비밀 값 없음: 결제 세션 ID 와 결제 오리진만 -->
  <button id="pay" type="button"
          th:data-session-id="${paymentSessionId}"
          th:data-pay-origin="${payOrigin}">결제하기</button>
</body>
</html>
```

**TS 런처 (`src/checkout/main.ts`)**
```ts
import 'vite/modulepreload-polyfill';

type CheckoutResult = { type: 'checkout.result'; sid: string; status: 'DONE' | 'CANCELED' | 'FAILED' };

const button = document.getElementById('pay') as HTMLButtonElement;
const sid = button.dataset.sessionId ?? '';
const payOrigin = button.dataset.payOrigin ?? '';

button.addEventListener('click', () => {
  const frame = document.createElement('iframe');
  frame.src = `${payOrigin}/checkout?sid=${encodeURIComponent(sid)}`;
  frame.allow = 'payment';
  frame.className = 'checkout-frame';
  document.body.append(frame);

  const onMessage = (event: MessageEvent<unknown>) => {
    if (event.origin !== payOrigin || event.source !== frame.contentWindow) return;
    const data = event.data as Partial<CheckoutResult>;
    if (data?.type !== 'checkout.result' || data.sid !== sid) return;
    window.removeEventListener('message', onMessage);
    frame.remove();
    // 브라우저 결과는 화면 전환용. 확정은 서버가 S2S 로 한다.
    window.location.assign(`/checkout/complete?sid=${encodeURIComponent(sid)}`);
  };
  window.addEventListener('message', onMessage);
});
```
(DOM 조작이 `createElement`·속성 대입뿐이라 Trusted Types 위반이 없다. 리다이렉트만 쓰는 1단계는 `window.location.assign(payOrigin + '/checkout?sid=…')` 한 줄이다.)

**Spring 컨트롤러 골격(자사 사이트, 이 저장소의 Lombok 규칙을 따름)**
```java
@Slf4j
@Controller
@RequiredArgsConstructor
public class CheckoutPageController {

    private final PaymentSessionClient paymentSessionClient; // 결제 API S2S 클라이언트(시크릿 키는 서버에만)
    private final OrderService orderService;
    private final CheckoutProperties checkoutProperties;

    @GetMapping("/checkout/{orderId}")
    public String checkout(@PathVariable String orderId, @AuthenticationPrincipal AuthUser user, Model model) {
        Order order = orderService.requireOwnedPending(orderId, user);
        PaymentSession session = paymentSessionClient.create(PaymentSessionCommand.from(order, checkoutProperties));
        model.addAttribute("paymentSessionId", session.getId());
        model.addAttribute("payOrigin", checkoutProperties.getPayOrigin());
        return "checkout";
    }

    @GetMapping("/checkout/complete")
    public String complete(@RequestParam("sid") String sessionId, @AuthenticationPrincipal AuthUser user, Model model) {
        PaymentResult result = paymentSessionClient.confirm(sessionId); // S2S: 상태·금액·주문 ID 조회/승인
        orderService.applyPaymentResult(result, user);                  // 금액·주문 대조, 멱등
        model.addAttribute("result", CheckoutResultView.from(result));
        return "checkout-complete";
    }
}
```
(세션 생성을 GET 에서 하면 새로고침마다 세션이 생기므로, 실제로는 "결제하기" POST(CSRF 보호)에서 만들고 응답으로 sid 를 주는 형태가 낫다. 위는 흐름을 보이기 위한 골격이다.)

**자사 사이트 CSP 예 [제안]**
```
Content-Security-Policy: default-src 'self'; script-src 'self'; frame-src https://pay.example.com;
  connect-src 'self'; img-src 'self'; object-src 'none'; base-uri 'none';
  require-trusted-types-for 'script'; frame-ancestors 'none'
```
**결제 오리진 CSP 예 [제안]**
```
Content-Security-Policy: default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self';
  connect-src 'self'; form-action 'self' <세션 returnUrl 오리진>; base-uri 'none';
  frame-ancestors <세션 부모 오리진>; require-trusted-types-for 'script'; trusted-types checkout
Cache-Control: no-store (HTML), 해시 파일명 정적 파일은 immutable
```

---

## 7. 키패드 서비스 설계안 (결제 오리진 안, 자체 구현 B 를 택할 때) [제안 — 전부 결정 전]

### 7.1 키 수명 선택지
| | ① 거래별 임시 서버 키 (권장안) | ② 장기 키 + 세션 nonce (TransKey 형) |
|---|---|---|
| 방식 | 키패드 발급마다 서버 ECDH P-256 키쌍 생성 → 개인키를 HSM/KMS KEK 로 감싸(AES-KW) Redis 에 TTL 저장 → 제출 때 GETDEL·언랩·ECDH | HSM 안 장기 키(ECDH 또는 RSA-OAEP), 클라이언트 임시 키·세션키만 매번 새로 |
| 전방 비밀성 | 있음(키패드 TTL 이 지나면 개인키 소멸) | 없음 |
| HSM 부하 | 언랩 1회/거래 (또는 HSM 내 임시 키 생성) | 복호/ECDH 1회/거래 |
| 키 관리 감사 | KEK 만 장기 관리 | 장기 키 교체 절차 필요 |
| 구현 난이도 | 중 | 하 |

### 7.2 암호 구성
- 클라이언트: WebCrypto `generateKey({name:'ECDH', namedCurve:'P-256'}, false, ['deriveBits'])` → `deriveBits` → `HKDF-SHA256`(salt = keypadId 바이트, info = `"keypad/v1|" + paymentSessionId + "|" + field`) → `AES-GCM-256`(12바이트 무작위 IV, **AAD = keypadId|paymentSessionId|field|layoutVersion**). 서버 공개키 JWK 는 키패드 발급 응답에 넣는다(같은 오리진 TLS) [일반 근거: W3C WebCrypto, RFC 5869, NIST SP 800-38D].
- 평문은 문자가 아니라 **누른 칸 번호 배열**(예 `[7,2,11,…]`)이다. 칸 → 숫자 매핑은 서버(Redis)에만 있다. 더미 칸을 섞어 길이를 고정한다(자릿수 노출 방지 — 최대 길이까지 채워 보내고 실제 길이는 암호문 안에).
- 서버(Java 25): `KeyAgreement("ECDH")` + HKDF(JDK 25 KDF API, JEP 510 — 확인 필요) + `Cipher("AES/GCM/NoPadding")`. 복호 실패·AAD 불일치·형식 오류는 **모두 같은 오류 하나**로 처리한다(오라클 방지).
- HPKE(RFC 9180)가 정석 구성이지만 브라우저 WebCrypto 에 기본 내장이 아니라 라이브러리가 필요하다 → 직접 조합 시 위 순서를 HPKE 의 base 모드와 같게 맞추는 것을 검토한다.
- 자체 구현 위험(OWASP 암호 지침 류): IV 재사용, AAD 누락, 오류 메시지 차이, 배열 난수 편향(`SecureRandom` + Fisher–Yates), 키패드 재사용, 타이밍 차이, 키 export 가능 설정. → 외부 암호 리뷰 필수.

### 7.3 Redis (CDE 전용)
| 키 | 값 | TTL | 소진 |
|---|---|---|---|
| `pay:keypad:{keypadId}` | 세션 ID·필드·칸 → 숫자 배열·감싼 개인키·배열 버전·발급 시각 | 180초(제안) | 제출 시 **GETDEL**(성공·실패 무관 1회용) |
| `pay:keypad:issued:{paymentSessionId}` | 발급 횟수 | 결제 세션 TTL | 한도(예 10회) 초과 시 결제 세션 종료 |

Redis 장애 시 키패드 발급·제출 모두 거부한다(fail-closed, 지금 서버의 세션 규칙과 같은 원칙).

### 7.4 API 모양 (결제 오리진, 지금 `/api/` 와 별개)
```
POST /checkout/api/keypads        { "sid": "…", "field": "CARD_PASSWORD_2" | "PAY_PASSWORD" }
 → 200 { "keypadId":"…", "imageUrl":"/checkout/api/keypads/{id}/image", "slots":12,
         "maxLength":2, "publicKey":{JWK P-256}, "alg":"ECDH-ES+HKDF-SHA256+A256GCM", "expiresInSeconds":180 }
GET  /checkout/api/keypads/{keypadId}/image   → image/png (no-store, 칸 배열이 그려진 이미지 — DOM 에 숫자 없음)
POST /checkout/api/payments/authenticate
     { "sid":"…", "keypad": { "keypadId":"…", "epk":{JWK}, "iv":"b64url", "ct":"b64url" }, … }
 → 200 { "step": "…" }  (이후 흐름은 결제 상품 설계에 따름)
```
오류 코드(지금 체계에 맞춘 제안, 모두 400 — 화면 오류 표시 후 새 키패드):
| code | 상황 |
|---|---|
| `KEYPAD_EXPIRED` | 키패드 없음·만료·이미 사용(구분하지 않음) |
| `KEYPAD_INVALID` | 복호 실패·AAD 불일치·형식 오류·길이 오류(**구분하지 않음**) |
| `KEYPAD_ISSUE_LIMIT_EXCEEDED` | 결제 세션당 발급 한도 초과 |
| `PAYMENT_SESSION_EXPIRED` | 결제 세션 만료 |
(카드 비밀번호 불일치는 카드사 응답 코드를 우리 `ErrorCode` 로 바꿔 내보내고 원문은 버린다 — 지금 규칙과 같음.)

### 7.5 로그·마스킹
- Logbook `json-body-fields` 에 `keypad`, `epk`, `iv`, `ct`, `publicKey`, `keypadId`, `sid` 와 상용 모듈을 쓰면 `__E2E_*`, `__K*` 계열을 추가한다. 키패드 이미지 응답 본문은 기록하지 않는다(경로 제외).
- 복호한 값은 지역 변수 → `byte[]`/`char[]` 를 사용 직후 0 으로 덮는다(Java 에서 완전 보장은 어렵다는 점 명시). 예외 메시지·toString 에 넣지 않는다.
- 감사 이벤트: `KEYPAD_ISSUE`·`KEYPAD_SUBMIT`(result = OK / EXPIRED / INVALID), 키패드 ID 해시 앞 8자.

### 7.6 앱(네이티브)
- 1안: 앱도 결제 오리진 결제창을 인앱 브라우저(SFSafariViewController/Custom Tabs) 또는 WebView 로 연다 → 키패드 코드 하나만 유지. WebView 는 결제 오리진만 허용하고 JS 브리지는 노출하지 않는다.
- 2안: 네이티브 보안 키패드(상용 네이티브 SDK 또는 자체 구현: 화면 캡처 차단 `FLAG_SECURE`/iOS 화면 녹화 감지, 같은 7.2 암호 구성을 플랫폼 암호 API 로). 앱 결제 화면을 네이티브로 만들 때만.
- 지금 앱의 기기 무결성 판정(`DeviceIntegrityService`)을 결제 진입 조건으로 재사용할 수 있다.

### 7.7 시험 전략
- 단위: Java 측 암·복호 왕복, **브라우저 WebCrypto ↔ Java 상호 운용 고정 벡터**(Playwright 로 브라우저에서 만든 암호문을 Java 테스트가 복호).
- 부정 시험: 재제출(GETDEL 이후 → `KEYPAD_EXPIRED`), 다른 sid·field 로 AAD 바꿔치기, IV·ct 1비트 변조, 만료, 다른 키패드 공개키로 암호화 → 모두 같은 400.
- 배열 난수: 수만 회 발급의 칸별 분포 카이제곱 검정(편향 탐지).
- 로그: 지금 저장소의 Logbook 테스트 방식처럼 운영 전략 속성으로 띄워 본문 마스킹 검증.
- CSP/Trusted Types: Playwright 에서 `securitypolicyviolation` 0건 확인. 11.6.1 수집기 자체도 스크립트 하나를 바꾼 배포로 경보가 나는지 시험.
- 외부: 암호 설계 리뷰, 모의해킹(금융보안원 또는 전문 업체), QSA 범위 검토.

---

## 8. 상용 모듈 PoC 점검표 (A 를 볼 때) [제안]
1. JS 가 `eval`/`new Function`/인라인 이벤트 핸들러/`innerHTML` 을 쓰는가 → 우리 `script-src 'self'` + Trusted Types 에서 동작하는가
2. 서버 SDK: Java 버전·Jakarta 네임스페이스·Spring Boot 4 호환, HTTP 세션 의존(다중 인스턴스 스티키 필요?) → Redis 같은 외부 저장소로 바꿀 수 있는가
3. 서버 개인키를 HSM/KMS 에 둘 수 있는가, 키 교체 절차, 전방 비밀성
4. 키패드 세션 일회성(재전송 차단)이 서버에서 보장되는가
5. JS 배포: 자체 호스팅·버전 고정·SRI 가능 여부(6.4.3), 업데이트 공지 주기
6. 웹뷰·모바일 브라우저·접근성(스크린리더 대응 방식 — 보안과 충돌)
7. 라이선스 단위(도메인·서버·트래픽), 가맹점 결제창에 쓰는 재배포 조건
8. 보안 인증·취약점 이력, 벤더의 PCI 관련 확인서 제공 여부

---

## 9. 결정이 필요한 항목
| # | 항목 | 선택지 | 누가 |
|---|---|---|---|
| 1 | 웹에서 받을 비밀 값 범위 | 카드 비밀번호 앞 2자리 / 결제 비밀번호(간편결제) / 카드번호 키인 / 생년월일 | 사업·사용자 |
| 2 | 키인 결제 재개 여부와 카드 정보 전송 방식 | 보류 유지 / 호스팅 결제창으로 재개 | 사용자 |
| 3 | 카드 비밀번호의 PCI 분류 | PIN(SAD) / 기타 인증 데이터 | QSA |
| 4 | 카드사·VAN 전달 규격 | 카드사 지정 암호화·HSM 변환 필요 여부 | 카드사·VAN 협의 |
| 5 | 카드정보 저장(빌링키) 여부 | 저장 안 함 / 토큰화 저장(적격 PG 요건 충족 필요) | 사업·법무 |
| 6 | 결제 오리진 분리 수준 | 별도 도메인 + 별도 클러스터·DB·Redis(권장) / 같은 클러스터 내 분리 | 아키텍처 |
| 7 | HSM | 온프레미스 HSM / 클라우드 HSM / 결제 암호 관리형 서비스 | 보안·인프라 |
| 8 | 키패드 구매/구축 | A(PoC 후) / B / D | 사용자(PoC 결과 보고 후) |
| 9 | 키 수명 | 거래별 임시 키 / 장기 키 + nonce | 보안 |
| 10 | 결제창 열기 방식 | 리다이렉트(1단계) / iframe 모달 / 팝업 | 사용자·UX |
| 11 | 자사 사이트 런처 형태 | npm 번들(권장) / 결제 오리진 script + SRI | 프론트 |
| 12 | 가맹점 확인서(FAQ 1588) 제공 | 제공 / 미제공(가맹점이 6.4.3·11.6.1 직접) | 컴플라이언스 |
| 13 | 11.6.1 변경 탐지 도구 | 자체 수집기 / 상용 서비스 | 보안 |
| 14 | 앱 결제 화면 | 결제창 WebView/인앱 브라우저 / 네이티브 키패드 | 앱 |
| 15 | 현행 감독규정·시행세칙에 입력 보안 조문이 있는지 | 법무 확인 | 법무·컴플라이언스 |

---

## 출처
(괄호 안은 이 문서에서 쓴 번호. 1~5 는 일반·학술, 6~8 은 키패드 구조, 10~13·20~24 는 국내 규제, 14~19·25~26 은 PCI, 27~30 은 PG 결제창.)

1. Wikipedia, Virtual keyboard — https://en.wikipedia.org/wiki/Virtual_keyboard
2. 네이버 클라우드 마켓플레이스, TouchEn mTranskey — https://www.ncloud.com/marketplace/TouchenmTranskey
3. 화면 가상 키보드 비밀번호 입력 취약점 분석(정보보호학회지, 2016) — https://koreascience.kr/article/JAKO201627037746751.page
4. 모바일 보안 키패드 취약점(2013) — https://koreascience.kr/article/JAKO201321963619877.pdf
5. 스마트폰 동적 가상키보드 취약점(2018) — https://koreascience.kr/article/CFKO201835372170994.page
6. TouchEn mTransKey 세팅 매뉴얼(GitHub gist, 제3자 정리) — https://gist.github.com/tinajeong/b809e436ffaa4da3684c479066b8d253
7. mTransKey 역분석 클라이언트 TransKey.php(제3자, 비공식) — https://github.com/aaei924/mTransKey/blob/main/TransKey.php
8. 금융 보안 서버의 개인키 유출 사고에 안전한 키 교환 프로토콜(정보보호학회논문지) — https://koreascience.kr/article/JAKO200922951807148.pub
9. (결번)
10. 디지털데일리(2014-11), 보안솔루션 설치 의무 삭제 추진 — https://www.ddaily.co.kr/page/view/2014111217525498735
11. 디지털타임스(2015-02-03), 전자금융거래시 보안프로그램 설치 의무조항도 삭제 — https://www.dt.co.kr/article/10920508
12. CIO Korea, 전자금융감독규정 제32조(내부 사용자 비밀번호 관리) 언급 기고 — https://www.cio.com/article/3523044/
13. 금융위원회 보도자료(2016-04-18), 소규모 PG 등록자본금 3억·OTP 의무 폐지 — https://fsc.go.kr/no010101/72100
14. PCI SSC FAQ 1588, SAQ A 스크립트 자격 기준 — https://www.pcisecuritystandards.org/faq/articles/Frequently_Asked_Question/how-does-an-e-commerce-merchant-meet-the-saq-a-eligibility-criteria-for-scripts · PCI SSC 블로그 https://blog.pcisecuritystandards.org/faq-clarifies-new-saq-a-eligibility-criteria-for-e-commerce-merchants
15. Cloud Security Alliance, PCI DSS 6.4.3 and 11.6.1 deep dive — https://cloudsecurityalliance.org/articles/pci-dss-6-4-3-and-11-6-1-a-deep-dive-into-payment-page-security-and-integrity-requirements
16. Report URI, PCI DSS 4.0.1 and Requirements 6.4.3 and 11.6.1 — https://blog.report-uri.com/pci-dss-4-0-1-and-requirements-6-4-3-and-11-6-1-what-changed-for-payment-page-scripts/ · Adyen script security https://docs.adyen.com/development-resources/pci-dss-compliance-guide/script-security · PCI SSC FAQ(3DS 스크립트와 6.4.3) https://www.pcisecuritystandards.org/faqs/how-does-pci-dss-requirement-6.4.3-apply-to-3ds-scripts-called-from-a-merchant-check-out-page-as-part-of-3ds-processing/
17. PCI SSC FAQ 1086, 암호화된 카드 데이터와 범위 — https://www.pcisecuritystandards.org/faq/articles/Frequently_Asked_Question/how-does-encrypted-cardholder-data-impact-pci-dss-scope · FAQ 1233 https://www.pcisecuritystandards.org/faqs/1233/
18. PCI SSC FAQ 1438, iframe SAQ A 결제 페이지 판단 — https://www.pcisecuritystandards.org/faq/articles/Frequently_Asked_Question/how-is-the-payment-page-determined-for-saq-a-merchants-using-iframe
19. Stripe, P2PE 설명(검증 P2PE 는 PCI 등재 장치) — https://stripe.com/resources/more/point-to-point-encryption-p2pe · J.P. Morgan page encryption(벤더 문서) https://developer.payments.jpmorgan.com/docs/commerce/online-payments/capabilities/online-payments/payment-enhancements/encryption
20. 전자신문(2014-10-01), 적격 PG 카드정보 저장 기준 — https://m.etnews.com/20141001000259
21. 여신전문금융업법 조문 목차(위키문헌) — https://ko.wikisource.org/wiki/여신전문금융업법 · 법률신문, 여신감독규정 개정 예고(카드사의 PG 평가) https://www.lawtimes.co.kr/news/articleViewAmp.html?idxno=229077
22. 국가법령정보센터 전자금융감독규정(2026-07-15 시행본 PDF) — https://www.law.go.kr/LSW/flDownload.do?flSeq=167118077 · 전자금융감독규정시행세칙(위키문헌, 구판) https://ko.wikisource.org/wiki/전자금융감독규정시행세칙
23. SBS Biz(2026-09-16), 금융위 PG사 보안 점검 — https://biz.sbs.co.kr/amp/article/20000334983
24. 법률신문, 全금융권 보안체계 혁신방안·전자금융감독규정 개정 예고(2026-11) — https://www.lawtimes.co.kr/news/articleViewAmp.html?idxno=230522
25. Visa, Data Security Compliance Requirements for Service Providers — https://vn.review.visa.com/content/dam/VCOM/regional/ap/documents/data-security-compliance-service-providers.pdf
26. PCI SSC FAQ(Direct Post 는 A-EP, iframe·redirect 는 A) — https://pcisecuritystandards.org/faq/articles/Frequently_Asked_Question/why-is-saq-a-ep-used-for-direct-post-while-saq-a-is-used-for-iframe-or-url-redirect · SAQ A-EP v4.0 https://listings.pcisecuritystandards.org/documents/PCI-DSS-v4-0-SAQ-A-EP.pdf
27. 토스페이먼츠 결제창 연동 가이드 — https://docs.tosspayments.com/en/integration
28. 토스페이먼츠 블로그, 결제위젯으로 결제 페이지 개발 — https://www.tosspayments.com/blog/articles/paytech-2
29. PortOne 문서, KG이니시스 연동(2차 자료) — https://portone.gitbook.io/docs-en/payment-integration-by-pg/payment-gateways/inicis
30. PortOne, PG 결제창 이용하기(2차 자료) — https://portone.gitbook.io/promotion/undefined-3/undefined-1/pg

일반 기술 참고(이번 조사에서 내용을 다시 확인하지 않은 표준 문서):
- W3C Web Cryptography API — https://www.w3.org/TR/WebCryptoAPI/
- RFC 5869 HKDF — https://www.rfc-editor.org/rfc/rfc5869 · RFC 9180 HPKE — https://www.rfc-editor.org/rfc/rfc9180 · RFC 8017 PKCS #1(RSA-OAEP) — https://www.rfc-editor.org/rfc/rfc8017
- NIST SP 800-38D (GCM) — https://csrc.nist.gov/pubs/sp/800/38/d/final
- OWASP Cryptographic Storage / Content Security Policy / HTML5 Security(postMessage) Cheat Sheets — https://cheatsheetseries.owasp.org/
- W3C Trusted Types — https://www.w3.org/TR/trusted-types/ · Subresource Integrity — https://www.w3.org/TR/SRI/
- Vite Backend Integration(manifest) — https://vite.dev/guide/backend-integration
- Spring Security CSRF — https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html
- PCI DSS v4.0.1 원문(6.4.3·11.6.1·3.3.1·3.6/3.7) — https://www.pcisecuritystandards.org/document_library/
