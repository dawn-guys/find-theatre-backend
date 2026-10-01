#!/usr/bin/env bash
# DB 또는 Valkey 비밀번호를 새 무작위 값으로 바꾼다. 새 값은 화면에 출력하지 않고 환경 파일에만 쓴다.
# 사용: sudo deploy/rotate-password.sh db
#       sudo deploy/rotate-password.sh redis
# 컨테이너를 다시 만들므로 수십 초 동안 서비스가 멈춘다. Valkey를 바꾸면 저장된 로그인 토큰·인증코드가 사라진다.
set -euo pipefail
source "$(dirname "$0")/lib.sh"

case "${1:-}" in
db) key=DB_PASSWORD ;;
redis) key=REDIS_PASSWORD ;;
*) die "사용법: sudo deploy/rotate-password.sh db|redis" ;;
esac

require_root
ENV_FILE="${APP_ENV_FILE:-/etc/findtheatre/app.env}"
grep -q "^$key=" "$ENV_FILE" || die "환경 파일에 $key 줄이 없습니다: $ENV_FILE"

new="$(openssl rand -hex 24)"

# 새 환경 파일을 먼저 만들어 둔다. 권한·소유자는 원래 파일과 같게 한다.
tmp="$(mktemp "$ENV_FILE.XXXXXX")"
trap 'rm -f "$tmp"' EXIT
chmod --reference="$ENV_FILE" "$tmp"
chown --reference="$ENV_FILE" "$tmp"
awk -v key="$key" -v val="$new" 'index($0, key "=") == 1 { print key "=" val; next } { print }' "$ENV_FILE" >"$tmp"

# DB 비밀번호는 볼륨을 처음 만들 때만 POSTGRES_PASSWORD로 정해진다. 이후에는 DB 안에서 바꿔야 한다.
# 컨테이너 안에서는 소켓 접속이라 지금 비밀번호 없이 바꿀 수 있다.
if [[ "$key" == DB_PASSWORD ]]; then
	printf "ALTER USER CURRENT_USER PASSWORD '%s'" "$new" \
		| compose exec -T postgres sh -c 'psql -v ON_ERROR_STOP=1 -X -q -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
fi

# 여기까지 실패하면 환경 파일과 DB가 그대로이므로 백업을 남기지 않는다(백업에도 비밀값이 있다).
backup="$ENV_FILE.bak-$(date +%Y%m%d-%H%M%S)"
cp -p "$ENV_FILE" "$backup"
mv "$tmp" "$ENV_FILE"
echo "$key를 바꿨습니다. 이전 환경 파일: $backup"

# 앱은 시작할 때 DB에 접속하지만 Valkey에는 요청이 올 때 접속한다. 없는 계정으로 로그인해
# DB 조회와 Valkey 기록을 모두 거치게 한다. 4xx(인증 실패, 잠금)면 연결 정상, 5xx면 연결 실패다.
check_connections() {
	local code
	code="$(compose exec -T app curl -s -o /dev/null -w '%{http_code}' --max-time 10 \
		-H 'Content-Type: application/json' \
		-d '{"email":"password-rotation-check@example.com","password":"x"}' \
		http://localhost:8080/api/auth/login)" || return 1
	echo "확인 요청 응답: $code"
	[[ "$code" == 4* ]]
}

# 바뀐 값을 쓰는 컨테이너(DB 또는 Valkey, 앱)를 다시 만든다.
if compose up -d --no-build && wait_for_app && check_connections; then
	rm -f "$backup"
	echo "완료: 앱이 새 비밀번호로 DB·Valkey에 연결됐습니다. 이전 환경 파일을 지웠습니다."
else
	echo "앱이 정상으로 돌아오지 않았습니다. sudo deploy/compose.sh logs --tail 50 app 으로 원인을 확인하세요." >&2
	echo "이전 환경 파일은 $backup 에 남겨 두었습니다(가이드의 '비밀번호 교체' 참고)." >&2
	exit 1
fi
