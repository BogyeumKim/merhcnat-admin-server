#!/usr/bin/env bash
# PreToolUse(Edit|Write): 새로 쓰는 내용이 CODING_GUIDE.md 규칙을 어기면 편집 전에 막는다(exit 2 + stderr).
# bash·awk·grep 만 쓴다(jq·python 없이). 검사 대상은 Write 의 content, Edit 의 new_string 뿐이다.
input=$(cat)

# JSON 문자열 값 하나를 꺼내 이스케이프(\n \t \" \\)를 푼다.
json_value() {
  printf '%s' "$input" | awk -v key="\"$1\"" '
    BEGIN { RS = "\001" }
    {
      i = index($0, key); if (i == 0) exit
      s = substr($0, i + length(key))
      sub(/^[ \t\r\n]*:[ \t\r\n]*"/, "", s)
      out = ""; n = length(s)
      for (p = 1; p <= n; p++) {
        c = substr(s, p, 1)
        if (c == "\\") {
          p++; e = substr(s, p, 1)
          if (e == "n") out = out "\n"; else if (e == "t") out = out "\t"
          else if (e == "u") { out = out "?"; p += 4 } else out = out e
        } else if (c == "\"") break
        else out = out c
      }
      printf "%s", out
    }'
}

file=$(json_value file_path)
[ -n "$file" ] || exit 0
text=$(json_value new_string)
[ -n "$text" ] || text=$(json_value content)
[ -n "$text" ] || exit 0

violations=""
add() { violations="${violations}  - $1"$'\n'; }
has() { printf '%s\n' "$text" | grep -v -E '^[[:space:]]*(//|\*|/\*)' | grep -q -E "$1"; }

case "$file" in
  */src/main/java/*.java)
    has '(^|[[:space:]])record[[:space:]]+[A-Z][A-Za-z0-9]*[[:space:]]*[(<]' && add "record 금지 → @Getter + final + @Builder(builderMethodName=\"with\", buildMethodName=\"create\") 불변 클래스 (가이드 4절)"
    has '@(Setter|Data)\b' && add "@Setter·@Data 금지 → 불변 클래스, 엔티티는 @NoArgsConstructor(PRIVATE) + @Builder (가이드 4절·2-3)"
    has '@Autowired' && add "필드 주입 금지 → @RequiredArgsConstructor 생성자 주입 (가이드 4절 Spring)"
    has '<\?[[:space:]>]|<\? extends|<\? super' && add "와일드카드 제네릭 금지(ResponseEntity<?> 포함) → 구체 타입"
    has 'LoggerFactory\.getLogger' && add "수동 로거 금지 → @Slf4j"
    has 'RestClient\.create\(|new RestTemplate\(|new ObjectMapper\(|new JsonMapper\(' && add "등록된 빈을 new 하지 않는다 → @HttpExchange + @ImportHttpServices / JsonMapper 빈 (가이드 4절 Spring)"
    has 'log\.(trace|debug|info|warn|error)\([^;]*"[[:space:]]*\+' && add "로그 문자열 + 금지 → 고정 문장 + [name: {}] (가이드 8절)"
    has 'log\.(trace|debug|info|warn|error)\([^;]*[^A-Za-z0-9_](e|ex|exception|cause|t)\.getMessage\(\)' && add "로그에 e.getMessage() 만 남기지 않는다 → 예외 객체를 마지막 인자로 (가이드 8절)"
    has '^package [a-z0-9_.]+\.config;' && add "config/ 패키지 금지 → 설정 클래스는 자기 관심사 패키지에 (가이드 2절)"
    has '(LocalDateTime|LocalDate|Instant|ZonedDateTime|OffsetDateTime)\.now\(\)' && add "시각은 주입받은 Clock 으로(now(clock)) — 인자 없는 now() 금지 (CLAUDE.md)"
    has 'HttpStatus\.(CREATED|ACCEPTED|NO_CONTENT|RESET_CONTENT|PARTIAL_CONTENT|NON_AUTHORITATIVE_INFORMATION|MULTI_STATUS)\b' && add "성공은 200 만 — 다른 2xx 금지 (CLAUDE.md HTTP 응답 규칙)"
    has '@PutMapping|@PatchMapping|RequestMethod\.(PUT|PATCH)' && add "HTTP 메서드는 GET·POST·DELETE 만 → 변경은 @PostMapping (사용자 결정 2026-12-10, HttpMethodFilter 가 그 외 405)"
    has 'FIXME|@author' && add "FIXME·@author 금지 → 필요하면 // TODO 무엇을 한 줄 (가이드 4절 주석)"
    case "$file" in
      */domain/*)
        has '^import (com\.baomidou|org\.apache\.ibatis|org\.springframework\.(web|http|data|jdbc|transaction)|[a-z.]+\.infrastructure\.)' \
          && add "domain 은 MyBatis·HTTP·저장 기술·infrastructure 를 import 하지 않는다 (가이드 2절)" ;;
    esac
    case "$file" in
      */api/dto/*)
        has 'Map<String,[[:space:]]*Object>' && add "Map 으로 요청·응답을 주고받지 않는다 → 이름 있는 DTO (가이드 4절)" ;;
    esac
    ;;
  */src/main/resources/*.xml)
    has '\$\{' && add "매퍼 XML 에 \${} 금지(SQL 인젝션) → #{} / <choose> (가이드 5절)" ;;
esac

if [ -n "$violations" ]; then
  printf '[guide-guard] %s\n%sCODING_GUIDE.md(및 CLAUDE.md 우선 항목) 에 맞게 고친 뒤 다시 편집하세요.\n' "$file" "$violations" >&2
  exit 2
fi
exit 0
