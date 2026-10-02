#!/usr/bin/env bash
# 그날 새벽 KOPIS 동기화 결과를 앱 로그에서 찾아 신호 감시(Healthchecks.io)에 보낸다. 앱 코드는 바꾸지 않는다.
# cron이 매일 08:30에 root로 실행한다(deploy/findtheatre.cron). dev 동기화는 06:00에 시작하고 실행 시간 한도는 110분이다.
#   SUCCESS                    → 성공 신호
#   일부 실패·중단·예외, 또는 종료 줄 없음 → 실패 신호(이유를 함께 보낸다)
# 종료 줄이 없는 흔한 이유는 동기화 뒤에 배포해 앱 로그가 사라진 경우다. 놓치는 쪽이 아니라 더 알리는 쪽으로 둔다.
# 수동: sudo deploy/sync-check.sh
set -euo pipefail
source "$(dirname "$0")/lib.sh"

require_root
PING_URL="$(env_value HEALTHCHECK_SYNC_URL)"
since="$(TZ=Asia/Seoul date +%F)T06:00:00+09:00"

result="$(compose logs --no-log-prefix --since "$since" app 2>/dev/null |
	grep -E "KOPIS 일일 동기화 (완료|일부 실패|중단)|Unexpected error occurred in scheduled task" | tail -1)" || true
echo "$(date '+%Y-%m-%dT%H:%M:%S%z') 동기화 결과 줄: ${result:-없음}"

if [[ "$result" == *"상태: SUCCESS"* ]]; then
	heartbeat "$PING_URL" ok
elif [[ -n "$result" ]]; then
	heartbeat "$PING_URL" fail "${result:0:500}"
else
	heartbeat "$PING_URL" fail "오늘 $since 이후 동기화 종료 로그가 없음(실행 안 됨, 아직 실행 중, 또는 배포로 로그가 사라짐)"
fi
