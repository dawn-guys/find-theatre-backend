# 에이전트 작업 규칙

AI 코딩 에이전트(Claude Code, Codex 등)가 이 저장소에서 따라야 하는 규칙입니다.
브랜치·커밋·PR 형식은 [README의 개발 규칙](README.md#개발-규칙)을 따릅니다.

## 커밋과 PR에 AI 표기를 넣지 않는다

- 커밋 메시지에 AI 도구의 `Co-Authored-By` 줄을 넣지 않습니다. (예: `Co-Authored-By: Claude ... <noreply@anthropic.com>`)
- PR 제목과 본문에 `Generated with Claude Code` 같은 생성 도구 문구나 링크를 넣지 않습니다.
- 커밋 작성자는 작업한 팀원의 Git 계정으로 둡니다. 함께 작업한 팀원의 `Co-Authored-By`는 그대로 씁니다.
- Squash and Merge할 때 합쳐진 커밋 메시지에 AI 표기가 남아 있으면 지우고 병합합니다.

Claude Code는 `.claude/settings.json`의 `attribution` 설정으로도 이 표기를 끕니다. 이 설정을 지우지 않습니다.
