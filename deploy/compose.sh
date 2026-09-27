#!/usr/bin/env bash
# 서버 Compose 명령. 기본 파일 + 서버 override를 서버 환경 파일과 함께 읽는다.
# 사용 예: sudo deploy/compose.sh up -d --build
#          sudo deploy/compose.sh logs -f app
#          sudo deploy/compose.sh config   (출력에 비밀번호가 포함되므로 공유하지 않는다)
set -euo pipefail

ENV_FILE="${APP_ENV_FILE:-/etc/findtheatre/app.env}"
cd "$(dirname "$0")/.."

# Compose 변수 치환은 셸 환경변수를 --env-file보다 우선한다. 셸에 아래 값이 있으면 DB·Valkey는 셸 값으로,
# 앱은 환경 파일 값으로 떠서 비밀번호가 어긋나므로 실행하지 않는다. sudo로 실행하면 셸 환경변수가 넘어오지 않는다.
conflicts=()
for var in DB_NAME DB_USERNAME DB_PASSWORD DB_PORT REDIS_PASSWORD REDIS_PORT APP_DOMAIN; do
	if [[ -n "${!var+x}" ]]; then
		conflicts+=("$var")
	fi
done
if (( ${#conflicts[@]} > 0 )); then
	echo "중단: 셸에 환경 파일과 겹치는 변수가 있습니다: ${conflicts[*]}" >&2
	echo "sudo deploy/compose.sh ... 로 실행하거나, unset 후 다시 실행하세요." >&2
	exit 1
fi

# 프로젝트 이름을 고정한다. 없으면 저장소 폴더 이름(예: repo)이 볼륨·네트워크 이름이 된다.
exec docker compose -p findtheatre --env-file "$ENV_FILE" \
	-f docker-compose.yml -f docker-compose.server.yml "$@"
