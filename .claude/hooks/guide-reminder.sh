#!/usr/bin/env bash
# UserPromptSubmit: 작업할 때마다 코드 가이드를 따르도록 짧게 알린다(stdout 이 대화 맥락에 붙는다).
[ -f "$CLAUDE_PROJECT_DIR/CODING_GUIDE.md" ] || exit 0
cat <<'MSG'
[코드 가이드] 서버 코드를 쓰거나 고칠 때는 CODING_GUIDE.md 를 따른다(처음 다루는 영역이면 해당 절을 먼저 읽는다).
CLAUDE.md 와 다르면 CLAUDE.md 가 우선(가이드 맨 아래 "demo 적용 메모"에 정리). 편집 전 위반은 .claude/hooks/guide-guard.sh 가 막는다.
MSG
