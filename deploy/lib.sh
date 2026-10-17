#!/usr/bin/env bash
# deploy/ 스크립트가 함께 쓰는 함수. 직접 실행하지 않고 source로 읽는다.

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOG_DIR="${FINDTHEATRE_LOG_DIR:-/var/log/findtheatre}"
# 배포 성공 판정에 쓰는 앱의 상태 확인 경로(Actuator). DB·Valkey 연결까지 확인해 UP이면 200, DOWN이면 503이다.
# 앱 컨테이너 안에서 직접 부르므로 Caddy의 감시 계정 인증을 거치지 않는다(앱 포트는 외부에 열려 있지 않다).
HEALTH_PATH="/actuator/health"
HEALTH_TIMEOUT="${HEALTH_TIMEOUT:-180}"
# 서버 밖(Caddy 경유)에서 앱이 응답하는지 볼 때 쓰는 경로. 로그인 없이 부를 수 있는 조회 API(지역 목록, DB 조회)라
# 200이면 Caddy → 앱 → DB가 이어진 것이다. API 문서(/v3/api-docs)는 Caddy의 문서 계정 인증 뒤에 있어 쓸 수 없다.
# 이 API의 경로나 인증 여부가 바뀌면 여기도 바꾼다.
PUBLIC_CHECK_PATH="/api/performances/areas"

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

# 앱 컨테이너 안에서 경로의 HTTP 응답 코드를 출력한다. 컨테이너가 없거나 응답이 없으면 000.
app_http_code() {
	local code
	code="$(compose exec -T app curl -s -o /dev/null -w '%{http_code}' --max-time 5 "http://localhost:8080$1" 2>/dev/null)" || true
	echo "${code:-000}"
}

# 앱의 상태 확인이 200(UP)이 될 때까지 기다린다. HEALTH_TIMEOUT초 안에 안 되면 실패.
# 시작 중(000)이거나 DOWN(503)이면 계속 기다린다. 배포한 새 버전과 비밀번호 교체·DB 복원의 판정에 쓴다.
app_ready() {
	local deadline=$((SECONDS + HEALTH_TIMEOUT)) code=000
	while ((SECONDS < deadline)); do
		code="$(app_http_code "$HEALTH_PATH")"
		if [[ "$code" == 200 ]]; then
			echo "상태 확인 응답: 200(UP)"
			return 0
		fi
		sleep 3
	done
	echo "상태 확인 응답: $code (200이 되지 않음. 503이면 DB·Valkey 등이 DOWN)"
	return 1
}

# 상태 확인 경로가 생기기 전 버전용 연결 확인. API 문서는 DB·Valkey 없이도 200이라, 없는 계정으로 로그인해
# DB 조회와 Valkey 기록을 모두 거치게 한다. 4xx면 연결 정상, 5xx면 연결 실패다. 같은 계정으로 여러 번 실패하면
# 로그인 잠금(429)이 걸려 DB 조회를 건너뛰므로, 확인할 때마다 다른 이메일을 쓴다(실패 기록은 Valkey에서 만료된다).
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

# 배포 실패 후 되돌린 이전 버전의 판정. 이전 버전이 상태 확인 경로가 생기기 전 것이면(응답 401·404) 예전 방식
# (API 문서 200 + 연결 확인)으로 본다. 상태 확인 경로가 있는 버전이면 app_ready와 같다(DOWN이면 실패).
# 새 버전 판정에는 쓰지 않는다. 새 버전의 상태 확인이 DOWN인데 API 문서로 통과시키면 안 되기 때문이다.
previous_app_ready() {
	local deadline=$((SECONDS + HEALTH_TIMEOUT)) code=000
	while ((SECONDS < deadline)); do
		code="$(app_http_code "$HEALTH_PATH")"
		case "$code" in
		200)
			echo "상태 확인 응답: 200(UP)"
			return 0
			;;
		401 | 404)
			if [[ "$(app_http_code /v3/api-docs)" == 200 ]]; then
				echo "이전 버전에 상태 확인 경로가 없어(응답 $code) API 문서와 연결 확인으로 판정합니다."
				check_connections
				return
			fi
			;;
		esac
		sleep 3
	done
	echo "상태 확인 응답: $code"
	return 1
}

# 서버 환경 파일에서 키 하나의 값을 읽는다(없으면 빈 값). 작은따옴표로 감싼 값은 따옴표를 벗긴다.
env_value() {
	local file="${APP_ENV_FILE:-/etc/findtheatre/app.env}" value
	value="$(grep "^$1=" "$file" 2>/dev/null | head -1 | cut -d= -f2-)" || true
	value="${value#\'}"
	echo "${value%\'}"
}

# 신호 감시(Healthchecks.io)에 결과를 보낸다. 주소가 비어 있으면 보내지 않는다.
#   heartbeat <주소> ok          성공 신호
#   heartbeat <주소> fail <설명>  실패 신호(설명은 감시 서비스의 기록에 남는다)
# 신호를 보내지 못해도 원래 작업의 결과는 바꾸지 않는다.
heartbeat() {
	local url="$1" result="$2" message="${3:-}"
	[[ -n "$url" ]] || { echo "신호 주소가 없어 신호를 보내지 않습니다."; return 0; }
	[[ "$result" == fail ]] && url="$url/fail"
	if curl -fsS -m 10 --retry 3 -o /dev/null --data-raw "$message" "$url"; then
		echo "신호 보냄: $result"
	else
		echo "경고: 신호를 보내지 못했습니다($result)." >&2
	fi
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
