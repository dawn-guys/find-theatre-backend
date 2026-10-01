#!/usr/bin/env bash
# 백업 파일을 임시 DB에 복원해 테이블별 행 수를 지금 DB와 나란히 보여준다. 서비스 중인 DB는 건드리지 않는다.
# 사용: sudo deploy/restore-test.sh /var/backups/findtheatre/findtheatre-YYYYMMDD-HHMMSS.dump
# 백업 뒤에 동기화 등으로 데이터가 바뀌었으면 행 수가 조금 다를 수 있다. 백업 직후에 실행하면 같아야 한다.
set -euo pipefail
source "$(dirname "$0")/lib.sh"

file="${1:?사용법: sudo deploy/restore-test.sh <백업 파일>}"
TEST_DB=findtheatre_restore_test

require_root
[[ -f "$file" ]] || die "파일이 없습니다: $file"

# 표준 입력의 SQL을 컨테이너 안 psql로 실행한다. 첫 인자는 DB 이름(빈 값이면 앱 DB), 나머지는 psql 옵션.
psql_in() {
	local db="$1"
	shift
	compose exec -T postgres sh -c \
		'db="${1:-$POSTGRES_DB}"; shift; exec psql -v ON_ERROR_STOP=1 -X -q -U "$POSTGRES_USER" -d "$db" "$@"' \
		sh "$db" "$@"
}

drop_test_db() {
	printf 'SET client_min_messages = warning;\nDROP DATABASE IF EXISTS %s;\n' "$TEST_DB" | psql_in postgres
}
trap drop_test_db EXIT

drop_test_db
echo "CREATE DATABASE $TEST_DB" | psql_in postgres
compose exec -T postgres sh -c 'exec pg_restore --exit-on-error --no-owner -U "$POSTGRES_USER" -d "$1"' sh "$TEST_DB" <"$file"
echo "복원 완료: $file"

# public 스키마의 테이블마다 행 수를 센다(PostGIS가 만드는 spatial_ref_sys 제외).
# 호출한 쪽에서 실패를 알 수 있게, 단계마다 결과를 확인해 실패하거나 비면 1을 돌려준다.
# (|| 뒤에서 불린 함수 안에서는 set -e가 동작하지 않는다.)
counts() {
	local query result
	query="$(psql_in "$1" -At <<'SQL'
select string_agg(format('select %L, count(*) from %I', table_name, table_name), ' union all ')
from information_schema.tables
where table_schema = 'public' and table_type = 'BASE TABLE' and table_name <> 'spatial_ref_sys'
SQL
)" || return 1
	[[ -n "$query" ]] || return 1
	result="$(echo "$query" | psql_in "$1" -At -F ' ')" || return 1
	[[ -n "$result" ]] || return 1
	sort <<<"$result"
}

restored_counts="$(counts "$TEST_DB")" || die "백업 복원본의 행 수를 세지 못했습니다."
live_counts="$(counts "")" || die "지금 DB의 행 수를 세지 못했습니다."

printf '%-32s %12s %12s\n' "테이블" "백업 복원본" "지금 DB"
report="$(join -a1 -a2 -e '-' -o '0,1.2,2.2' <(echo "$restored_counts") <(echo "$live_counts") \
	| awk '{ printf "%-32s %12s %12s%s\n", $1, $2, $3, ($2 == $3 ? "" : "  <- 다름") }')"
[[ -n "$report" ]] || die "행 수 비교 결과가 비었습니다."
echo "$report"

# 행 수가 다르거나 한쪽에만 있는 테이블이 있으면 실패로 끝낸다.
diffs="$(grep -c -- '<- 다름' <<<"$report" || true)"
if ((diffs > 0)); then
	echo "실패: $diffs개 테이블이 다릅니다. 백업 뒤에 데이터가 바뀌었을 수 있으니, 백업 직후 다시 실행해 같은지 확인하세요." >&2
	exit 1
fi
echo "일치: 모든 테이블의 행 수가 같습니다."
