# 앞단 nginx 작업 정리 (서버 기준)

> 작성 2026-12-10. 서버 저장소에는 nginx 설정 파일을 두지 않는다(사용자 결정). 이 문서는 인프라 작업자가 할 일만 정리한다.
> 전제(사용자 결정 2026-12-10): 웹과 API 를 **같은 도메인**에 두고 경로로 나눈다 — 웹 `/web/**`, 앱·웹 API `/api/**`. 같은 출처라 CORS·OPTIONS 를 쓰지 않는다.

---

## 1. 트래픽 기준 — 어떤 요청이 어디로 가는가

### 1-1. 경로별 흐름
| 요청 경로 | 보내는 곳 | 허용 메서드 | 비고 |
|---|---|---|---|
| `/api/**` | Spring API 서버 | 메서드 필터는 서버가 담당(GET·POST·DELETE 외 405 + problem+json) | nginx 에서 메서드를 거르지 않는다(거르면 nginx HTML 오류가 나가 앱·웹 오류 계약이 깨짐) |
| `/web/assets/**` | 웹 빌드 결과(dist) 정적 파일 | GET | 해시 붙은 파일. 없으면 404(index.html 로 대체 금지) |
| `/web/**` (그 외) | 웹 정적 파일, 없으면 `/web/index.html` (SPA fallback) | GET | `/web/menu/faq` 처럼 바로 열어도 동작하게 |
| `/web` | `/web/` 로 301 | GET | |
| `/actuator/**` | **외부 차단(404)** | — | 헬스체크는 내부망에서 서버로 직접 |
| 그 밖(`/` 등) | 404 | — | 쓰지 않는 경로는 열지 않는다 |
| `http://` 전체 | `https://` 로 301 | — | |

- `/api/**` 에는 SPA fallback 을 절대 걸지 않는다(없는 API 가 HTML 200 으로 바뀌면 앱이 성공으로 오해).
- 앱(네이티브)과 웹(WebView)은 모두 같은 `/api/**` 를 부른다. 웹은 같은 출처 상대 경로 `/api/...` 로만 호출한다.
- 이 도메인에는 우리 웹·API 외의 콘텐츠(사용자 업로드 파일, 다른 서비스 페이지 등)를 올리지 않는다. 웹 브리지와 CSP 가 같은 출처를 신뢰하므로, 같은 출처의 다른 콘텐츠는 토큰 탈취 통로가 된다.

### 1-2. 클라이언트 IP·프로토콜 전달
- 서버는 `forward-headers-strategy: native`(Tomcat RemoteIpValve) + `server.tomcat.remoteip.remote-ip-header: x-real-ip` 로 **신뢰 프록시가 준 X-Real-IP·X-Forwarded-Proto 만** 쓴다(사용자 결정 2026-12-13, X-Forwarded-For 는 읽지 않는다). 감사 로그 IP·HSTS 판단이 여기에 달려 있다.
- nginx 는 `X-Real-IP` 를 **항상 실제 접속 IP 로 덮어쓴다**(`proxy_set_header X-Real-IP $remote_addr;`). 클라이언트가 보낸 X-Real-IP 가 그대로 넘어가면 감사 로그 IP 가 위조된다. 쓰지 않는 `X-Forwarded-For` 는 넘기지 않는다(`proxy_set_header X-Forwarded-For "";`).
- `X-Forwarded-Proto` 는 `$scheme`(https)으로 넘긴다 — 서버가 HTTPS 로 인식해야 HSTS 등 보안 헤더가 붙는다.
- nginx 앞에 LB·WAF 가 있으면 nginx `realip` 모듈로 그 대역만 신뢰해 원래 IP 를 먼저 복원한다(`set_real_ip_from <LB·WAF 대역>; real_ip_header <LB 가 주는 헤더>; real_ip_recursive on;`). 복원하지 않으면 `$remote_addr` 가 LB 주소라 X-Real-IP 에 LB 주소가 들어간다.
- 서버 설정 `server.tomcat.remoteip.internal-proxies` 를 nginx 주소(정규식)만으로 좁힌다. 기본값은 사설 대역 전체라 같은 네트워크의 다른 호스트도 X-Real-IP 를 위조할 수 있다. 서버에는 nginx·LB 헬스체크 외 직접 접속을 막는다(보안그룹).

### 1-3. 헬스체크
- LB·k8s 는 **서버에 직접** `GET /actuator/health` (HEAD·OPTIONS 는 서버가 405). nginx 를 거쳐 외부에서 열지 않는다.
- 웹 정적 파일 헬스체크가 필요하면 `GET /web/index.html`.

### 1-4. 남용 방어(rate limit)
- 요청량 제한은 **WAF 담당**(사용자 결정). 서버·nginx 에 만들지 않는다. WAF 규칙 대상: `/api/auth/**`(login, otp/send·verify, biometric/verify, password/temp, integrity/nonce)와 `/api/users/me/step-up/**`.

---

## 2. nginx 기준 — 설정에서 할 일

### 2-1. 기본
- [ ] `server_tokens off` (버전 비노출).
- [ ] TLS 1.2·1.3 만, 80 → 443 301.
- [ ] 정의된 `server_name` 외 Host 로 온 요청은 기본 server 에서 444/404(Host 헤더 공격 방지).

### 2-2. `/api/` (location `^~ /api/`)
- [ ] `proxy_pass` → Spring(업스트림 주소는 배포 값).
- [ ] `proxy_set_header Host $host; X-Real-IP $remote_addr; X-Forwarded-For ""; X-Forwarded-Proto $scheme;`
- [ ] `client_max_body_size 64k` (서버 상한과 같게 — 서버도 413 problem+json 으로 막는다).
- [ ] 캐시 금지(서버가 `Cache-Control: no-store` 를 보낸다. nginx `proxy_cache` 를 쓰지 않는다).
- [ ] `proxy_intercept_errors off` (서버의 problem+json 오류 본문을 그대로 전달).
- [ ] 메서드 제한·SPA fallback 을 넣지 않는다.
- [ ] 타임아웃: `proxy_read_timeout` 은 서버 처리 시간에 맞춰 정한다(기본 60s).
- [ ] 아래 2-5 공통 보안 헤더(서버도 모든 응답에 nosniff·X-Frame-Options·no-store 를 붙인다 — 405·413·방화벽 400·Tomcat 오류 포함. nginx 는 HSTS 등 나머지를 더하고, 같은 이름은 중복되지 않게 2-5 주의 참고).

### 2-3. `/web/` 정적 파일
- [ ] `location ^~ /web/assets/` : `try_files $uri =404;` + `Cache-Control: public, max-age=31536000, immutable`.
- [ ] `location ^~ /web/` : `try_files $uri /web/index.html;` (SPA fallback).
- [ ] `location = /web/index.html` : `Cache-Control: no-cache` (새 배포가 바로 보이게. index.html 을 오래 캐시하면 옛 화면이 남는다).
- [ ] 해시 없는 정적 파일(`/web/open-source-licenses.json`, `/web/favicon.svg`)도 `no-cache`(웹 README 캐시 규칙과 같게).
- [ ] 메서드는 GET 만: `if ($request_method != GET) { return 405; }` (`limit_except` 는 HEAD 를 자동 허용하고 거부 시 403 이라 쓰지 않는다).
- [ ] 소스맵(`*.map`)이 배포 산출물에 있으면 404(웹은 운영 빌드에서 소스맵을 뺀다).
- [ ] 디렉터리 목록 `autoindex off`.

### 2-4. 차단
- [ ] `location ^~ /actuator/ { return 404; }`
- [ ] 그 밖 `location / { return 404; }`
- [ ] 숨김 파일 `location ~ /\. { return 404; }`

### 2-5. 보안 헤더 (모든 응답, `always`)
| 헤더 | 값 |
|---|---|
| Strict-Transport-Security | `max-age=31536000; includeSubDomains` (preload 는 도메인 전체 HTTPS 확인 뒤 선택) |
| X-Content-Type-Options | `nosniff` |
| Referrer-Policy | `no-referrer` |
| X-Frame-Options | `DENY` |
| Permissions-Policy | `camera=(), microphone=(), geolocation=(), payment=()` (웹이 쓰는 기능이 생기면 조정) |
| Cross-Origin-Opener-Policy | `same-origin` |
| Content-Security-Policy (`/web/` 응답만) | 웹 확정값(웹 da00656): `default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; font-src 'self'; connect-src 'self'; object-src 'none'; frame-src 'none'; base-uri 'none'; form-action 'self'; require-trusted-types-for 'script'; trusted-types 'none'; frame-ancestors 'none'` (index.html meta 에도 같은 값이 있고 meta 에는 frame-ancestors 만 빠져 있다 — 바꿀 때 둘을 함께) |

- **함정**: nginx `add_header` 는 하위 블록(location)에 add_header 가 하나라도 있으면 상위(server) 것을 **전혀 물려받지 않는다**. 헤더 묶음을 별도 파일로 만들어 각 location 에 `include` 한다.
- `frame-ancestors` 는 `<meta>` CSP 로는 적용되지 않으므로 반드시 헤더로 낸다.
- CSP 는 두 곳에서 동시에 적용된다: 웹 `index.html` 의 `<meta>`(frame-ancestors 제외) + nginx 헤더. 브라우저는 **둘 다** 지켜야 통과시키므로, 정책을 바꿀 때는 두 곳을 같은 값으로 함께 고친다(한쪽만 풀면 효과 없음).
- nonce 는 쓰지 않는다(사용자 결정 2026-12-10). `index.html` 을 정적 파일 그대로 내보내면 된다(`sub_filter` 불필요).
- 서버 응답에 Spring 이 이미 붙인 헤더와 겹치면 중복이 생길 수 있다 — `/api/` 에서는 `proxy_hide_header` 로 서버 값을 숨기고 nginx 값 하나만 내거나, 같은 값인지 확인한다.

### 2-6. 로그
- [ ] access log 에 쿼리스트링·Authorization 헤더를 남기지 않는다(토큰·개인정보). 경로·status·응답 시간·`$request_id` 정도.
- [ ] 요청 ID 를 서버 추적(traceparent)과 맞추려면 `$request_id` 를 헤더로 넘기는 것은 선택(서버는 W3C traceparent 를 이어받는다).

### 2-7. 배포 전 확인
- [ ] `nginx -t` 문법 검사.
- [ ] `curl -I https://<도메인>/web/menu/faq` → 200 + index.html, `Cache-Control: no-cache`, CSP.
- [ ] `curl -I https://<도메인>/web/assets/<없는파일>.js` → 404.
- [ ] `curl -i -X PUT https://<도메인>/api/devices/me` → 405 + `application/problem+json` + `Allow: GET, POST, DELETE`(서버 응답 그대로).
- [ ] `curl -i https://<도메인>/api/nope` → 401 problem+json(HTML 아님).
- [ ] `curl -i https://<도메인>/actuator/health` → 404(외부 차단).
- [ ] `curl -i -H 'X-Real-IP: 1.2.3.4' -H 'X-Forwarded-For: 1.2.3.4' ...` → 서버 감사 로그 IP 가 1.2.3.4 가 아니라 실제 접속 IP.
- [ ] 64KB 초과 본문 POST → 413.

## 근거
- AWS — 같은 도메인 SPA·API 경로 분리: https://aws.amazon.com/blogs/networking-and-content-delivery/improve-single-page-application-spa-performance-with-a-same-domain-policy-using-amazon-cloudfront
- OWASP HTTP Headers Cheat Sheet: https://cheatsheetseries.owasp.org/cheatsheets/HTTP_Headers_Cheat_Sheet.html
- nginx add_header 상속: https://nginx.org/en/docs/http/ngx_http_headers_module.html#add_header
- Spring Security 기본 보안 헤더: https://docs.spring.io/spring-security/reference/features/exploits/headers.html
