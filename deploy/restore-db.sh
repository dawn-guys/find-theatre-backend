#!/usr/bin/env bash
# 백업 파일로 서비스 DB를 되돌린다. 지금 DB는 지우지 않고 이름을 바꿔 남긴다.
# 사용: sudo deploy/restore-db.sh /var/backups/findtheatre/findtheatre-YYYYMMDD-HHMMSS.dump
#       sudo deploy/restore-db.sh --abort    중간에 멈춘 복원을 복원 전 DB로 되돌린다
#       sudo deploy/restore-db.sh --finish   검증까지 끝난 뒤 멈췄을 때 외부 연결만 연다
# 옵션: --skip-current-backup  지금 DB가 망가져 백업할 수 없을 때
#       --allow-schema-diff    백업과 지금 DB의 스키마가 달라도 진행할 때. 스키마 변경을 되돌리면서 차이가 그 SQL의 변경뿐임을
#                              확인했거나, 지금 DB가 망가져 비교가 의미 없을 때만 쓴다(앱 버전이 백업과 맞아야 한다)
# 백업 시각 이후의 가입·찜·동기화 데이터는 서비스 DB에서 사라진다. 전환 직전까지의 데이터는 남겨 둔 이전 DB에 있다.
# 모든 로그인이 풀린다(JWT 비밀키 교체, Valkey 비움). 가이드: docs/docker/server-deploy-guide.md
# 웹 푸시 기기 토큰도 비워지며, 사용자가 다시 로그인하면 다시 등록된다.
#
# 순서와 실패 시 상태
#   1. 확인: 백업 목차, 남은 복원 DB 없음, 사람이 DB 이름 입력           실패 → 아무것도 바뀌지 않음
#   2. 새 DB(<DB>_restore_new)에 복원하고 구조·시퀀스·스키마를 검사       실패 → 새 DB 삭제, 서비스 그대로
#      (이 동안 앱은 지금 DB로 계속 서비스한다)
#   3. 지금 DB 추가 백업                                                  실패 → 새 DB 삭제, 서비스 그대로
#   4. 전환: Caddy·앱 중지 → JWT 비밀키 교체·Valkey 비움 → 이름 맞바꿈    실패 → 외부 차단 유지, --abort
#   5. 기기 토큰 비움 → 앱 내부 검증 → 통과하면 Caddy 시작                실패 → 앱 중지·외부 차단 유지, --abort
# 진행 단계는 상태 파일에 남겨, 강제 종료·서버 재시작 뒤에도 다시 실행하면 감지한다.
set -euo pipefail
source "$(dirname "$0")/lib.sh"

STATE_FILE="$RESTORE_STATE_FILE"
ENV_FILE="${APP_ENV_FILE:-/etc/findtheatre/app.env}"

mode=restore
file=""
skip_current_backup=0
allow_schema_diff=0
for arg in "$@"; do
	case "$arg" in
	--abort) mode=abort ;;
	--finish) mode=finish ;;
	--skip-current-backup) skip_current_backup=1 ;;
	--allow-schema-diff) allow_schema_diff=1 ;;
	-*) die "알 수 없는 옵션: $arg" ;;
	*) file="$arg" ;;
	esac
done

require_root
# compose exec -T는 표준 입력을 읽어 버린다. 확인 입력은 따로 떼어 둔 3번으로만 읽고, 나머지 명령에는 빈 입력을 준다.
exec 3<&0 </dev/null
umask 077
mkdir -p "$(dirname "$STATE_FILE")"
take_lock

# ---- DB 조작 (모두 관리 DB postgres에 접속해서 한다. 대상 DB에 접속하면 이름을 바꿀 수 없다) ----

admin_sql() { psql_in postgres -At; }

db_oid() { echo "select oid from pg_database where datname = '$1'" | admin_sql; }
db_name_of_oid() { echo "select datname from pg_database where oid = $1" | admin_sql; }

# 새 연결을 막고, 남은 연결을 끊고, 모두 끊긴 것을 확인한다.
close_connections() {
	local name="$1" left
	echo "ALTER DATABASE \"$name\" WITH ALLOW_CONNECTIONS false" | admin_sql
	for _ in $(seq 1 20); do
		left="$(echo "select count(*) from pg_stat_activity where datname = '$name'" | admin_sql)"
		[[ "$left" == 0 ]] && return 0
		echo "select pg_terminate_backend(pid) from pg_stat_activity where datname = '$name' and pid <> pg_backend_pid()" |
			admin_sql >/dev/null
		sleep 1
	done
	die "$name 에 남은 연결($left개)을 끊지 못했습니다."
}

rename_db() { echo "ALTER DATABASE \"$1\" RENAME TO \"$2\"" | admin_sql; }
allow_connections() { echo "ALTER DATABASE \"$1\" WITH ALLOW_CONNECTIONS true" | admin_sql; }
drop_db() { printf 'SET client_min_messages = warning;\nDROP DATABASE IF EXISTS "%s";\n' "$1" | admin_sql; }

# 이름이 가리키는 DB가 기록한 OID와 같을 때만 지운다. 다른 DB를 잘못 지우지 않기 위해서다.
drop_if_oid() {
	local name="$1" oid="$2"
	[[ -n "$oid" && "$(db_oid "$name")" == "$oid" ]] && drop_db "$name"
}

# 앱이 쓰기 전에 확인할 수 있는 최소 구조: 필요한 테이블, PostGIS 동작, ID 시퀀스가 최대 ID 뒤에 있는지.
check_structure() {
	local db="$1" t bad
	for t in theatres performances performance_intro_images performance_ticketing_sites users wishlists; do
		[[ "$(echo "select to_regclass('public.$t') is not null" | psql_in "$db" -At)" == t ]] ||
			{ echo "테이블 없음: $t" >&2; return 1; }
	done
	echo "select ST_Distance('SRID=4326;POINT(127 37.5)'::geography, 'SRID=4326;POINT(127 37.6)'::geography) > 0" |
		psql_in "$db" -At | grep -qx t || { echo "PostGIS 거리 계산 실패" >&2; return 1; }
	# 다음에 발급할 ID(last_value, 한 번도 안 썼으면 그 값 자체)가 최대 ID보다 커야 새 행 저장이 키 중복으로 실패하지 않는다.
	# 테이블마다 검사하는 쿼리를 만들어 실행하고, 뒤처진 테이블 이름만 돌려받는다.
	local query
	query="$(psql_in "$db" -At <<'SQL'
select string_agg(format(
	'select %L where (select coalesce(max(%I), 0) from public.%I) >= (select last_value + case when is_called then 1 else 0 end from public.%I)',
	t.relname, a.attname, t.relname, s.relname), ' union all ')
from pg_class s
join pg_depend d on d.objid = s.oid and d.deptype in ('a', 'i')
join pg_class t on t.oid = d.refobjid
join pg_attribute a on a.attrelid = t.oid and a.attnum = d.refobjsubid
where s.relkind = 'S' and t.relkind = 'r' and t.relnamespace = 'public'::regnamespace
SQL
)" || { echo "시퀀스 검사 실패" >&2; return 1; }
	[[ -n "$query" ]] || { echo "ID 시퀀스를 찾지 못함" >&2; return 1; }
	bad="$(echo "$query" | psql_in "$db" -At)" || { echo "시퀀스 검사 실패" >&2; return 1; }
	[[ -z "$bad" ]] || { echo "ID 시퀀스가 최대 ID보다 뒤에 있지 않음: $(tr '\n' ' ' <<<"$bad")" >&2; return 1; }
}

# 컬럼·인덱스·제약·확장을 한 줄씩 정렬해 뽑는다. 두 DB를 비교하는 데 쓴다.
schema_signature() {
	psql_in "$1" -At -F '|' <<'SQL'
select 'col', table_name, column_name, data_type, coalesce(character_maximum_length::text, ''), is_nullable, coalesce(column_default, '')
  from information_schema.columns where table_schema = 'public'
union all
select 'idx', tablename, indexname, indexdef, '', '', '' from pg_indexes where schemaname = 'public'
union all
select 'con', conrelid::regclass::text, conname, pg_get_constraintdef(oid), '', '', ''
  from pg_constraint where connamespace = 'public'::regnamespace
union all
select 'ext', extname, extversion, '', '', '', '' from pg_extension
order by 1, 2, 3
SQL
}

# 앱 컨테이너 안에서 공연 목록과 지도 조회(PostGIS 거리 정렬)가 200인지 본다.
check_service() {
	local path code
	for path in '/api/performances?size=1' \
		'/api/theatres?swLat=37.55&swLng=126.95&neLat=37.61&neLng=127.05&lat=37.582&lng=127.002'; do
		code="$(compose exec -T app curl -s -o /dev/null -w '%{http_code}' --max-time 10 "http://localhost:8080$path")" || code="응답 없음"
		echo "내부 확인 $path → $code"
		[[ "$code" == 200 ]] || return 1
	done
}

# 환경 파일의 JWT 비밀키를 새 값으로 바꾼다. 기존 access·refresh 토큰이 모두 서명 검증에 실패한다.
rotate_jwt_secret() {
	local tmp new
	grep -q '^JWT_SECRET=' "$ENV_FILE" || return 1
	new="$(openssl rand -hex 32)"
	tmp="$ENV_FILE.new-$(date +%Y%m%d-%H%M%S)"
	cp -p "$ENV_FILE" "$tmp" || return 1
	awk -v val="$new" 'index($0, "JWT_SECRET=") == 1 { print "JWT_SECRET=" val; next } { print }' "$ENV_FILE" >"$tmp" &&
		[[ "$(wc -l <"$tmp")" == "$(wc -l <"$ENV_FILE")" ]] && grep -qx "JWT_SECRET=$new" "$tmp" &&
		mv "$tmp" "$ENV_FILE" || { rm -f "$tmp"; return 1; }
}

# Valkey에는 로그인·메일 인증 정보만 있다(캐시 없음). 비워서 refresh 토큰·OAuth 교환 코드를 무효화한다.
flush_valkey() { compose exec -T redis valkey-cli FLUSHALL | grep -qx OK; }

# ---- 상태 파일 ----

phase=""
db=""
staging=""
old=""
live_oid=""
staging_oid=""

save_state() {
	phase="$1"
	cat >"$STATE_FILE.tmp" <<EOF
phase=$phase
backup=$file
db=$db
staging=$staging
old=$old
live_oid=$live_oid
staging_oid=$staging_oid
updated=$(date '+%Y-%m-%dT%H:%M:%S%z')
EOF
	mv "$STATE_FILE.tmp" "$STATE_FILE"
	sync "$STATE_FILE"
}

load_state() {
	[[ -f "$STATE_FILE" ]] || die "끝나지 않은 복원이 없습니다($STATE_FILE 없음)."
	local key val
	while IFS='=' read -r key val; do
		case "$key" in
		phase) phase="$val" ;; backup) file="$val" ;; db) db="$val" ;; staging) staging="$val" ;;
		old) old="$val" ;; live_oid) live_oid="$val" ;; staging_oid) staging_oid="$val" ;;
		esac
	done <"$STATE_FILE"
	[[ -n "$db" && -n "$live_oid" ]] || die "상태 파일을 읽지 못했습니다: $STATE_FILE"
}

# 끝날 때(중단 포함) 단계에 따라 정리하거나 안내한다. SIGKILL·서버 종료 때는 실행되지 않으므로 상태 파일이 기준이다.
on_exit() {
	local code=$?
	case "$phase" in
	staging)
		drop_if_oid "$staging" "$staging_oid" 2>/dev/null || true
		rm -f "$STATE_FILE"
		;;
	switching | verifying)
		echo "중단: 외부 연결(Caddy)을 막은 채로 두었습니다. 상태: $STATE_FILE
복원 전 DB로 되돌리려면: sudo deploy/restore-db.sh --abort" >&2
		;;
	verified)
		echo "중단: 검증은 끝났지만 외부 연결을 확인하지 못했습니다(Caddy가 떠 있을 수 있음).
다시 확인하고 열려면: sudo deploy/restore-db.sh --finish   복원 전으로 되돌리려면: sudo deploy/restore-db.sh --abort" >&2
		;;
	esac
	exit "$code"
}
trap on_exit EXIT
trap 'exit 130' INT TERM HUP

# 앱을 띄워 내부에서만 검증하고, 통과하면 외부 연결을 연다. 실패하면 앱을 멈추고 외부 차단을 유지한다.
start_and_open() {
	psql_in "$db" <<'SQL' || die "웹 푸시 기기 토큰을 비우지 못했습니다. 앱과 외부 연결은 막은 채로 둡니다."
DO $$
BEGIN
    IF to_regclass('public.device_tokens') IS NOT NULL THEN
        TRUNCATE TABLE public.device_tokens;
    END IF;
END;
$$;
SQL
	echo "웹 푸시 기기 토큰 정리를 마쳤습니다(테이블이 있는 경우 비웠습니다)."
	compose up -d --no-build --force-recreate app
	if ! app_ready || ! check_service; then
		echo "앱 로그의 오류 줄:" >&2
		compose logs --no-log-prefix --tail 500 app 2>/dev/null |
			grep -E ' ERROR |^[a-zA-Z_$.]+(Exception|Error)(: |$)|^Caused by: ' | tail -15 >&2 || true
		compose stop app || true
		die "앱 확인에 실패해 앱을 멈추고 외부 연결을 막은 채로 두었습니다. 로그: sudo deploy/compose.sh logs --tail 200 app"
	fi
	save_state verified
	open_external
}

# Caddy를 띄우고 서버 안에서 도메인으로 HTTPS 응답을 확인한 뒤에 상태 파일을 지운다(Caddy가 요청을 받기까지 잠깐 걸린다).
# 응답을 확인하지 못하면 상태 파일(verified)을 남기고 1로 끝낸다. --finish로 다시 확인하거나 --abort로 되돌린다.
open_external() {
	local domain code=""
	compose up -d --no-build caddy
	domain="$(compose exec -T caddy printenv APP_DOMAIN)" || domain=""
	for _ in $(seq 1 30); do
		code="$(curl -sk -o /dev/null -w '%{http_code}' --max-time 5 --resolve "$domain:443:127.0.0.1" "https://$domain$PUBLIC_CHECK_PATH")" || true
		if [[ "$code" == 200 ]]; then
			rm -f "$STATE_FILE"
			phase=""
			echo "외부 연결을 열었습니다(https://$domain 응답 200)."
			return 0
		fi
		sleep 1
	done
	die "DB 복원과 앱 확인은 끝났지만 Caddy가 응답하지 않습니다(마지막 응답: ${code:-없음}). 확인: sudo deploy/compose.sh logs --tail 50 caddy"
}

# ---- --finish / --abort ----

if [[ "$mode" == finish ]]; then
	load_state
	[[ "$phase" == verified ]] || die "검증까지 끝난 복원이 아닙니다(단계: $phase). --abort를 쓰세요."
	app_ready && check_service || die "앱 확인에 실패했습니다. 외부 연결은 막은 채로 둡니다."
	open_external
	exit 0
fi

if [[ "$mode" == abort ]]; then
	load_state
	echo "복원 전 상태로 되돌립니다(멈춘 단계: $phase)."
	if [[ "$phase" == staging ]]; then
		# 전환 전이라 서비스는 그대로다. 만들던 새 DB만 지운다.
		if [[ -z "$staging_oid" && -n "$(db_oid "$staging")" ]]; then
			die "$staging 이 남아 있지만 이번 복원이 만든 것인지 기록이 없습니다. 내용을 확인한 뒤 직접 지우세요."
		fi
		drop_if_oid "$staging" "$staging_oid" || true
		rm -f "$STATE_FILE"
		phase=""
		echo "되돌렸습니다. 서비스는 바뀌지 않았습니다."
		exit 0
	fi
	# 외부부터 막는다. 외부를 열던 중에 멈췄다면 Caddy가 이미 떠 있을 수 있다.
	compose stop caddy
	compose stop app
	live_name="$(db_name_of_oid "$live_oid")"
	[[ -n "$live_name" ]] || die "복원 전 DB(OID $live_oid)를 찾을 수 없습니다. 직접 확인이 필요합니다."
	if [[ "$live_name" != "$db" ]]; then
		occupant="$(db_oid "$db")"
		if [[ -n "$occupant" ]]; then
			[[ "$occupant" == "$staging_oid" ]] ||
				die "$db 이름을 기록에 없는 DB(OID $occupant)가 쓰고 있습니다. 직접 확인이 필요합니다."
			close_connections "$db"
			rename_db "$db" "$staging"
		fi
		close_connections "$live_name"
		rename_db "$live_name" "$db"
	fi
	allow_connections "$db"
	drop_if_oid "$staging" "$staging_oid" || true
	phase=verifying
	start_and_open
	echo "복원 전 DB로 되돌리고 외부 연결을 열었습니다. JWT 비밀키가 바뀌었다면 모두 다시 로그인해야 합니다."
	exit 0
fi

# ---- 복원 ----

[[ -n "$file" ]] || die "사용법: sudo deploy/restore-db.sh <백업 파일> | --abort | --finish"
if [[ -e "$STATE_FILE" ]]; then
	cat "$STATE_FILE" >&2
	die "끝나지 않은 복원이 있습니다. 위 상태를 보고 --abort(복원 전으로) 또는 --finish(검증 끝, 외부만 열기)를 먼저 실행하세요."
fi
[[ -f "$file" ]] || die "파일이 없습니다: $file"
file="$(realpath "$file")"
compose exec -T postgres pg_restore --list <"$file" >/dev/null || die "백업 파일의 목차를 읽지 못했습니다: $file"

db="$(compose exec -T postgres printenv POSTGRES_DB)"
[[ "$db" =~ ^[a-z_][a-z0-9_]*$ ]] || die "DB 이름을 확인하지 못했습니다: $db"
staging="${db}_restore_new"
live_oid="$(db_oid "$db")"
[[ -n "$live_oid" ]] || die "서비스 DB($db)가 없습니다. 이 스크립트는 기존 DB를 바꾸는 용도입니다."
[[ -z "$(db_oid "$staging")" ]] ||
	die "$staging 이 이미 있습니다. 이전 복원이 남긴 것일 수 있어 지우지 않았습니다. 내용을 확인한 뒤 직접 지우세요."

echo "백업 파일: $file"
echo "  만든 시각: $(date -r "$file" '+%Y-%m-%d %H:%M:%S')  크기: $(du -h "$file" | cut -f1)"
echo "서비스 DB: $db"
echo "이 백업을 만든 시각 이후의 가입·찜·동기화 데이터는 서비스 DB에서 사라집니다(이전 DB로 남겨 둡니다)."
echo "전환하는 동안 서비스가 멈추고, 모든 사용자의 로그인이 풀립니다."
read -r -u 3 -p "계속하려면 DB 이름($db)을 입력하세요: " answer || answer=""
[[ "$answer" == "$db" ]] || die "입력이 달라 멈춥니다. 아무것도 바뀌지 않았습니다."
exec 3<&-

stamp="$(date +%Y%m%d_%H%M%S)"
old="${db}_before_${stamp}"

# 2. 새 DB에 복원하고 검사한다. 앱은 계속 지금 DB로 서비스한다.
save_state staging
echo "CREATE DATABASE \"$staging\"" | admin_sql
staging_oid="$(db_oid "$staging")"
save_state staging
echo "새 DB에 복원 중: $staging"
compose exec -T postgres sh -c 'exec pg_restore --exit-on-error --single-transaction --no-owner -U "$POSTGRES_USER" -d "$1"' \
	sh "$staging" <"$file" || die "복원에 실패했습니다(백업 파일 손상 등). 새 DB를 지웠고 서비스는 그대로입니다."
check_structure "$staging" || die "복원한 DB의 구조 검사에 실패했습니다. 새 DB를 지웠고 서비스는 그대로입니다."
# 양쪽을 따로 읽어 실패를 확인한다(둘 다 실패해 빈 결과끼리 같다고 보는 일을 막는다).
# 지금 DB가 망가져 읽지 못하면 다르다고 보고 멈춘다.
staging_sig="$(schema_signature "$staging")" && [[ -n "$staging_sig" ]] ||
	die "복원한 DB의 스키마를 읽지 못했습니다. 새 DB를 지웠고 서비스는 그대로입니다."
live_sig="$(schema_signature "$db")" || live_sig="(지금 DB의 스키마를 읽지 못함)"
# 차이 줄(- 지금 DB, + 백업)만 남긴다. 파일이 비어 있으면 같다.
diff -U0 <(echo "$live_sig") <(echo "$staging_sig") | grep -E '^[-+][^-+]' >"$LOG_DIR/restore-schema-diff.txt" || true
if [[ -s "$LOG_DIR/restore-schema-diff.txt" ]]; then
	if ((allow_schema_diff)); then
		echo "경고: 스키마가 다르지만 --allow-schema-diff로 진행합니다. 차이: $LOG_DIR/restore-schema-diff.txt" >&2
	else
		head -20 "$LOG_DIR/restore-schema-diff.txt" >&2
		die "백업과 지금 DB의 스키마가 다릅니다(위 차이, - 지금 DB, + 백업. 전체: $LOG_DIR/restore-schema-diff.txt).
스키마 변경을 되돌리는 중이면 앱 버전을 맞추고 차이가 되돌리는 SQL의 변경뿐인지 확인한 뒤(가이드 '스키마 변경 되돌리기'),
지금 DB가 망가져 비교가 의미 없다면 그대로 --allow-schema-diff를 붙여 다시 실행하세요. 새 DB를 지웠고 서비스는 그대로입니다."
	fi
fi
echo "복원·검사 완료. 테이블별 행 수:"
echo "select string_agg(format('select %L, count(*) from %I', table_name, table_name), ' union all ' order by table_name)
	from information_schema.tables where table_schema = 'public' and table_type = 'BASE TABLE' and table_name <> 'spatial_ref_sys'" |
	psql_in "$staging" -At | psql_in "$staging" -At -F ' ' | sed 's/^/  /'

# 3. 지금 DB를 한 번 더 백업한다. 전환 직전까지의 데이터는 이름을 바꿔 남기는 이전 DB에도 있다.
if ((skip_current_backup)); then
	echo "지금 DB 백업을 건너뜁니다(--skip-current-backup)."
else
	"$REPO_DIR/deploy/backup.sh" || die "지금 DB를 백업하지 못했습니다. 새 DB를 지웠고 서비스는 그대로입니다.
지금 DB가 망가져 백업할 수 없다면 --skip-current-backup을 붙이세요."
fi

# 4. 전환. 여기부터 실패하면 외부 차단을 유지하고 --abort로 되돌린다.
save_state switching
blocked_at=$SECONDS
echo "전환 시작: 외부 연결과 앱을 멈춥니다."
compose stop caddy
compose stop app
rotate_jwt_secret || die "JWT 비밀키를 바꾸지 못했습니다."
flush_valkey || die "Valkey를 비우지 못했습니다."
close_connections "$db"
rename_db "$db" "$old"
close_connections "$staging"
rename_db "$staging" "$db"
allow_connections "$db"
save_state verifying
echo "전환 완료: 이전 DB는 $old (연결 차단)"

# 5. 내부 검증 후 외부 연결을 연다.
start_and_open
echo "완료: 서비스가 멈춘 시간 $((SECONDS - blocked_at))초."
echo "이전 DB $old 에 전환 직전까지의 데이터가 있습니다. 필요 없다고 확인되면 지우세요:"
echo "  echo 'DROP DATABASE \"$old\"' | sudo deploy/compose.sh exec -T postgres sh -c 'psql -U \"\$POSTGRES_USER\" -d postgres'"
