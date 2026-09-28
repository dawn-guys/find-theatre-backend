#!/usr/bin/env bash
# DB 백업. pg_dump 커스텀 형식(-Fc) 파일을 서버 안 백업 폴더에 만들고, 7일이 지난 파일을 지운다.
# cron이 매일 root로 실행한다(deploy/findtheatre.cron). 수동: sudo deploy/backup.sh
# 복원 확인: sudo deploy/restore-test.sh <백업 파일>
set -euo pipefail
source "$(dirname "$0")/lib.sh"

BACKUP_DIR="${BACKUP_DIR:-/var/backups/findtheatre}"
KEEP_DAYS=7

require_root
umask 077
mkdir -p "$BACKUP_DIR"

file="$BACKUP_DIR/findtheatre-$(date +%Y%m%d-%H%M%S).dump"
tmp="$file.partial"
trap 'rm -f "$tmp"' EXIT

echo "$(date '+%Y-%m-%dT%H:%M:%S%z') 백업 시작"
compose exec -T postgres sh -c 'pg_dump -Fc -U "$POSTGRES_USER" -d "$POSTGRES_DB"' >"$tmp"
# 파일이 끝까지 쓰였고 읽을 수 있는지 목차를 읽어 확인한다. 실패하면 완성된 백업으로 남기지 않는다.
compose exec -T postgres pg_restore --list <"$tmp" >/dev/null
mv "$tmp" "$file"
echo "$(date '+%Y-%m-%dT%H:%M:%S%z') 백업 완료: $file ($(du -h "$file" | cut -f1))"

# 매일 같은 시각에 만들므로, 7일에서 30분 모자란 시간보다 오래된 파일을 지우면 오늘 것을 포함해 7개가 남는다.
find "$BACKUP_DIR" -name 'findtheatre-*.dump' -mmin +$((KEEP_DAYS * 24 * 60 - 30)) -print -delete \
	| sed 's/^/오래된 백업 삭제: /'
