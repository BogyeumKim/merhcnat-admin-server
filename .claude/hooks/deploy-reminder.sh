#!/usr/bin/env bash
# UserPromptSubmit: 프롬프트에 배포 관련 단어가 있으면 운영 배포 때 잊기 쉬운 Sentry 항목을 사용자 화면과 대화 맥락에 함께 띄운다.
# (사용자 요청 2026-12-13 — 자세한 절차는 CLAUDE.md "운영 배포 체크리스트")
python3 -c '
import sys, json, re
try:
    prompt = json.load(sys.stdin).get("prompt", "")
except Exception:
    sys.exit(0)
if not re.search(r"배포|deploy|릴리스|릴리즈|release|운영\s*반영|운영\s*서버|\bprod(uction)?\b", prompt, re.IGNORECASE):
    sys.exit(0)
checklist = (
    "[배포 체크리스트 - Sentry] "
    "1) 운영 환경 변수 SENTRY_DSN(없으면 오류 알림이 오지 않음, 기동은 정상이라 티가 안 남) "
    "2) jar 를 만드는 빌드에 SENTRY_AUTH_TOKEN(없으면 업로드만 건너뛰어 이슈에 소스 줄이 안 보임, 업로드한 그 빌드의 jar 를 배포) "
    "3) 배포 후 sentry release create/set-commits/finalize/deploy <version> production 로 배포 표시 "
    "4) 커밋 연결(의심 커밋)은 Sentry GitHub 연동 필요(사용자 몫). 자세한 내용은 CLAUDE.md 운영 배포 체크리스트."
)
print(json.dumps({
    "systemMessage": checklist,
    "hookSpecificOutput": {"hookEventName": "UserPromptSubmit", "additionalContext": checklist},
}, ensure_ascii=False))
'
