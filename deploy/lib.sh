#!/usr/bin/env bash
# deploy/ 스크립트가 함께 쓰는 함수. 직접 실행하지 않고 source로 읽는다.

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOG_DIR="${FINDTHEATRE_LOG_DIR:-/var/log/findtheatre}"
# 배포 성공 판정에 쓰는 경로. 앱 컨테이너 안에서 이 경로가 200이면 앱이 요청을 받을 수 있다고 본다.
HEALTH_PATH="/v3/api-docs"
HEALTH_TIMEOUT="${HEALTH_TIMEOUT:-180}"

die() {
	echo "중단: $*" >&2
	exit 1
}

require_root() {
	[[ $EUID -eq 0 ]] || die "sudo로 실행하세요."
}

compose() {
	"$REPO_DIR/deploy/compose.sh" "$@"
}

# 저장소는 clone한 사용자 소유이고, GitHub 배포 키도 그 사용자의 ~/.ssh에 있다.
# root로 git을 실행하면 소유자가 달라 거부되고 배포 키도 못 쓰므로 소유자로 실행한다.
repo_git() {
	local owner
	owner="$(stat -c %U "$REPO_DIR")"
	if [[ "$(id -un)" == "$owner" ]]; then
		git -C "$REPO_DIR" "$@"
	else
		sudo -u "$owner" git -C "$REPO_DIR" "$@"
	fi
}

# 앱이 HEALTH_PATH에 200으로 응답할 때까지 기다린다. HEALTH_TIMEOUT초 안에 응답하지 않으면 실패.
# 컨테이너가 재시작 중이거나 아직 뜨는 중이면 exec나 curl이 실패하므로 계속 기다린다.
wait_for_app() {
	local deadline=$((SECONDS + HEALTH_TIMEOUT))
	while ((SECONDS < deadline)); do
		if compose exec -T app curl -fsS -o /dev/null --max-time 5 "http://localhost:8080$HEALTH_PATH" 2>/dev/null; then
			return 0
		fi
		sleep 3
	done
	return 1
}
