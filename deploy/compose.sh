#!/usr/bin/env bash
# 서버 Compose 명령. 기본 파일 + 서버 override를 서버 환경 파일과 함께 읽는다.
# 사용 예: sudo deploy/compose.sh up -d --build
#          sudo deploy/compose.sh logs -f app
#          sudo deploy/compose.sh config   (출력에 비밀번호가 포함되므로 공유하지 않는다)
set -euo pipefail

ENV_FILE="${APP_ENV_FILE:-/etc/findtheatre/app.env}"
cd "$(dirname "$0")/.."

# 프로젝트 이름을 고정한다. 없으면 저장소 폴더 이름(예: repo)이 볼륨·네트워크 이름이 된다.
exec docker compose -p findtheatre --env-file "$ENV_FILE" \
	-f docker-compose.yml -f docker-compose.server.yml "$@"
