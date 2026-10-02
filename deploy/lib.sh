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

# HEALTH_PATH는 DB·Valkey 없이도 200을 돌려준다. 앱은 시작할 때 DB 스키마를 검사하지만 Valkey에는
# 요청이 올 때 처음 접속하므로, 없는 계정으로 로그인해 DB 조회와 Valkey 기록을 모두 거치게 한다.
# 4xx면 연결 정상, 5xx면 연결 실패다. 같은 계정으로 여러 번 실패하면 로그인 잠금(429)이 걸려 DB 조회를
# 건너뛰므로, 확인할 때마다 다른 이메일을 쓴다(실패 기록은 Valkey에서 만료된다).
check_connections() {
	local code email
	email="connection-check-$(date +%s)-$RANDOM@example.com"
	code="$(compose exec -T app curl -s -o /dev/null -w '%{http_code}' --max-time 10 \
		-H 'Content-Type: application/json' \
		-d "{\"email\":\"$email\",\"password\":\"x\"}" \
		http://localhost:8080/api/auth/login)" || code="응답 없음"
	echo "DB·Valkey 연결 확인 요청 응답: $code"
	[[ "$code" == 4* ]]
}

# 앱이 응답하고 DB·Valkey에도 연결되는지. 배포와 비밀번호 교체의 성공 판정에 쓴다.
app_ready() {
	wait_for_app && check_connections
}

# 표준 입력의 SQL을 컨테이너 안 psql로 실행한다. 첫 인자는 DB 이름(빈 값이면 앱 DB), 나머지는 psql 옵션.
psql_in() {
	local db="$1"
	shift
	compose exec -T postgres sh -c \
		'db="${1:-$POSTGRES_DB}"; shift; exec psql -v ON_ERROR_STOP=1 -X -q -U "$POSTGRES_USER" -d "$db" "$@"' \
		sh "$db" "$@"
}

# 배포·비밀번호 교체·DB 복원이 동시에 돌지 않게 같은 잠금을 잡는다(스크립트가 끝나면 풀린다).
# 하나가 컨테이너를 멈춘 사이 다른 하나가 compose up으로 다시 띄우는 일을 막는다.
take_lock() {
	mkdir -p "$LOG_DIR"
	exec 9>"$LOG_DIR/deploy.lock"
	flock -n 9 || die "다른 배포·비밀번호 교체·DB 복원이 진행 중입니다."
}

# 서비스 DB 복원(restore-db.sh)이 중간에 멈춘 상태면 다른 작업을 하지 않는다. take_lock 뒤에 부른다
# (잠금 전에 검사하면 검사와 잠금 사이에 복원이 시작될 수 있다).
# 이 상태에서 앱이나 Caddy를 다시 띄우면 검증하지 않은 DB로 외부 요청을 받는다.
RESTORE_STATE_FILE="${FINDTHEATRE_STATE_DIR:-/var/lib/findtheatre}/restore.state"
require_no_pending_restore() {
	[[ ! -e "$RESTORE_STATE_FILE" ]] ||
		die "끝나지 않은 DB 복원이 있습니다($RESTORE_STATE_FILE). 가이드의 '복원이 중간에 멈췄을 때'를 먼저 처리하세요."
}
