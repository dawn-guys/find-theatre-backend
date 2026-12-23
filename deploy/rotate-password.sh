#!/usr/bin/env bash
# DB 또는 Valkey 비밀번호를 새 무작위 값으로 바꾼다. 새 값은 화면에 출력하지 않고 환경 파일에만 쓴다.
# 사용: sudo deploy/rotate-password.sh db
#       sudo deploy/rotate-password.sh redis
# 컨테이너를 다시 만들므로 수십 초 동안 서비스가 멈춘다. Valkey를 바꾸면 저장된 refresh 토큰·인증코드가 사라진다
# (이미 발급된 access token은 만료될 때까지 유효하다. 즉시 모두 로그아웃시키려면 JWT 비밀키도 바꾼다).
# Valkey를 교체하면 웹 푸시 기기 토큰도 비워지며, 사용자가 다시 로그인하면 다시 등록된다.
set -euo pipefail
source "$(dirname "$0")/lib.sh"

case "${1:-}" in
db) key=DB_PASSWORD ;;
redis) key=REDIS_PASSWORD ;;
*) die "사용법: sudo deploy/rotate-password.sh db|redis" ;;
esac

require_root
take_lock
require_no_pending_restore
ENV_FILE="${APP_ENV_FILE:-/etc/findtheatre/app.env}"
grep -q "^$key=" "$ENV_FILE" || die "환경 파일에 $key 줄이 없습니다: $ENV_FILE"

new="$(openssl rand -hex 24)"
old="$(grep "^$key=" "$ENV_FILE" | head -1 | cut -d= -f2-)"
stamp="$(date +%Y%m%d-%H%M%S)"
backup="$ENV_FILE.bak-$stamp"
tmp="$ENV_FILE.new-$stamp"

# 끝날 때(중단 포함) 남길 파일은 진행 단계로 정한다.
#   prepare: DB를 바꾸기 전. 바뀐 것이 없으므로 백업과 새 값 파일을 지운다.
#   critical: DB 변경을 시작한 뒤 환경 파일 교체나 DB 원복이 확인되기 전. DB가 어느 비밀번호인지
#             단정할 수 없어 둘 다 남기고 다시 실행하라고 안내한다.
#   swapped: 환경 파일을 바꾼 뒤. 새 값 파일은 환경 파일이 됐고, 백업은 성공했을 때만 지운다.
phase=prepare
cleanup() {
	case "$phase" in
	prepare) rm -f "$tmp" "$backup" ;;
	critical)
		echo "중단: DB 비밀번호를 바꾸는 도중에 멈췄거나 결과를 확인하지 못했습니다. DB가 새 비밀번호일 수 있습니다.
새 값 파일($tmp)과 이전 환경 파일($backup)을 남겼습니다(내용은 출력하지 마세요).
DB가 떠 있는지 확인한 뒤 같은 명령을 다시 실행하면 DB 비밀번호를 새로 정하고 환경 파일과 맞춥니다.
성공하면 남은 두 파일을 지우세요:
  sudo deploy/rotate-password.sh db" >&2
		;;
	esac
}
trap cleanup EXIT
# 신호로 끝날 때도 cleanup이 확실히 돌게 한다.
trap 'exit 130' INT TERM HUP

# 1. DB를 바꾸기 전에 백업과 새 환경 파일을 모두 만든다. cp -p로 권한·소유자를 원래 파일과 같게 한다.
cp -p "$ENV_FILE" "$backup"
cp -p "$ENV_FILE" "$tmp"
awk -v key="$key" -v val="$new" 'index($0, key "=") == 1 { print key "=" val; next } { print }' "$ENV_FILE" >"$tmp"
if [[ "$(wc -l <"$tmp")" != "$(wc -l <"$ENV_FILE")" ]] || ! grep -qx "$key=$new" "$tmp"; then
	die "새 환경 파일을 만들지 못했습니다. 아무것도 바뀌지 않았습니다."
fi

# DB 비밀번호는 볼륨을 처음 만들 때만 POSTGRES_PASSWORD로 정해진다. 이후에는 DB 안에서 바꿔야 한다.
# 컨테이너 안에서는 소켓 접속이라 지금 비밀번호 없이 바꿀 수 있다.
alter_db_password() {
	printf "ALTER USER CURRENT_USER PASSWORD '%s'" "$1" \
		| compose exec -T postgres sh -c 'psql -v ON_ERROR_STOP=1 -X -q -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
}

# 2. DB 비밀번호를 바꾼다. 이 명령을 시작하는 순간부터 중단되면 두 파일을 남긴다.
# 명령이 실패해도 변경은 적용됐을 수 있다(적용 직후 연결이 끊긴 경우 등). 원래 값으로 다시 설정해 확인되면
# 아무것도 바뀌지 않은 것이고, 그것도 실패하면 DB 상태를 알 수 없으므로 두 파일을 남긴다.
if [[ "$key" == DB_PASSWORD ]]; then
	phase=critical
	if ! alter_db_password "$new"; then
		if [[ "$old" != *"'"* ]] && alter_db_password "$old"; then
			phase=prepare
			die "DB 비밀번호를 바꾸지 못해 원래 값으로 다시 설정했습니다. 아무것도 바뀌지 않았습니다."
		fi
		die "DB 비밀번호를 바꾸지 못했고, 원래 값으로 다시 설정하지도 못해 DB 상태를 확인할 수 없습니다."
	fi
fi

# 3. 환경 파일을 바꾼다. 실패하면 DB 비밀번호를 원래 값으로 되돌린다.
if ! mv "$tmp" "$ENV_FILE"; then
	if [[ "$key" == REDIS_PASSWORD ]]; then
		die "환경 파일을 바꾸지 못했습니다. 아무것도 바뀌지 않았습니다."
	fi
	if [[ "$old" != *"'"* ]] && alter_db_password "$old"; then
		phase=prepare
		die "환경 파일을 바꾸지 못해 DB 비밀번호를 원래 값으로 되돌렸습니다. 아무것도 바뀌지 않았습니다."
	fi
	# 되돌리기가 실패로 끝나도 적용됐을 수 있어 DB가 어느 비밀번호인지 단정할 수 없다. 두 파일을 남기고(critical)
	# 다시 실행하게 한다. 다시 실행하면 DB 비밀번호를 새로 정하므로 DB가 어느 값이든 맞춰진다.
	die "환경 파일을 바꾸지 못했고, DB 비밀번호를 원래 값으로 되돌리지도 못했습니다.
환경 파일을 바꾸지 못한 원인(디스크 여유, 권한 등)을 먼저 해결하세요."
fi
phase=swapped
echo "$key를 바꿨습니다. 이전 환경 파일: $backup"

# Valkey 교체 전에 앱을 멈춰 토큰 등록과 조회를 막고, 이전 로그인 기록으로 판정할 수 없는 토큰을 지운다.
token_cleanup_failed=0
if [[ "$key" == REDIS_PASSWORD ]]; then
	clear_device_tokens_sql="$(cat <<'SQL'
DO $$
BEGIN
    IF to_regclass('public.device_tokens') IS NOT NULL THEN
        TRUNCATE TABLE public.device_tokens;
    END IF;
END;
$$;
SQL
)"
	if compose stop app && psql_in "" <<<"$clear_device_tokens_sql"; then
		echo "웹 푸시 기기 토큰 정리를 마쳤습니다(테이블이 있는 경우 비웠습니다)."
	else
		token_cleanup_failed=1
	fi
fi

# 4. 바뀐 값을 쓰는 컨테이너(DB 또는 Valkey, 앱)를 다시 만들고 연결을 확인한다.
status=0
if compose up -d --no-build && app_ready; then
	rm -f "$backup"
	echo "완료: 앱이 새 비밀번호로 DB·Valkey에 연결됐습니다. 이전 환경 파일을 지웠습니다."
else
	echo "앱이 정상으로 돌아오지 않았습니다. sudo deploy/compose.sh logs --tail 50 app 으로 원인을 확인하세요." >&2
	echo "이전 환경 파일은 $backup 에 남겨 두었습니다(가이드의 '비밀번호 교체' 참고)." >&2
	status=1
fi
if ((token_cleanup_failed)); then
	echo "경고: 웹 푸시 기기 토큰을 비우지 못했습니다. 다음 명령으로 직접 비우세요." >&2
	cat >&2 <<'COMMAND'
sudo deploy/compose.sh exec -T postgres sh -c 'exec psql -v ON_ERROR_STOP=1 -X -q -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL'
COMMAND
	printf '%s\n' "$clear_device_tokens_sql" 'SQL' >&2
fi
exit "$status"
