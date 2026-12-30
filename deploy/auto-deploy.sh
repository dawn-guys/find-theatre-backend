#!/usr/bin/env bash
# 자동 배포. cron이 5분마다 실행한다(deploy/findtheatre.cron). 서버가 아직 반영하지 않은 새 커밋이 원격에 있고
# 그 커밋의 이미지(GitHub Actions가 만든다)가 준비됐으면 deploy.sh로 배포한다. 배포와 되돌리기는 deploy.sh가 그대로 한다.
# 아래 경우에는 배포하지 않고 조용히 끝낸다(다음 실행에서 다시 본다).
#   - 예약 작업이 도는 시간대. 앱을 다시 띄우면 그 작업이 빠지거나 로그가 사라진다
#   - 다른 배포·복원이 진행 중이거나, 이 스크립트가 이미 돌고 있을 때
#   - 새 커밋이 없거나, 그 커밋의 이미지가 아직 없을 때(빌드 중이거나 빌드 실패)
# 배포가 실패하면(STOP_SCHEMA, ROLLBACK 등) 그 커밋은 다시 시도하지 않는다. 새 커밋이 오거나
# 사람이 deploy.sh를 실행할 때까지 둔다. 아무 일도 안 한 실행은 기록하지 않는다.
# 결과: deploy.sh가 deploy.log에, 이 스크립트가 auto-deploy.log에 남긴다.
# 서버 환경 파일에 HEALTHCHECK_DEPLOY_URL이 있으면 배포 성공·실패를 신호 감시(Healthchecks.io)에 보낸다.
# 수동: sudo deploy/auto-deploy.sh   (가이드: docs/docker/server-deploy-guide.md)
set -euo pipefail
source "$(dirname "$0")/lib.sh"

# deploy.sh의 REGISTRY_IMAGE와 같아야 한다.
REGISTRY_IMAGE=ghcr.io/dawn-guys/find-theatre-backend
STATE_DIR="${FINDTHEATRE_STATE_DIR:-/var/lib/findtheatre}"
# 실패한 커밋의 해시를 적어 둔다. 같은 커밋을 5분마다 되풀이해서 배포하지 않기 위해서다.
SKIP_FILE="$STATE_DIR/auto-deploy.skip"
DEPLOY_LOG="$LOG_DIR/deploy.log"

say() {
	echo "$(date '+%Y-%m-%dT%H:%M:%S%z') $*"
}

# 서버 시간대와 무관하게 한국 시간(HHMM) 기준으로 배포를 피할 시간대인지 본다. 앱이 다시 뜨는 데 7분쯤 걸리므로 시작 전 여유를 둔다.
#   03:20~03:45  백업(03:30), 알림 정리(03:30)
#   05:50~08:35  KOPIS 동기화(dev 06:00 시작, 최대 110분), 동기화 결과 확인(08:30)
#   09:50~10:10  일일 알림 생성(10:00)
in_quiet_window() {
	local now
	now=$((10#$(TZ=Asia/Seoul date +%H%M)))
	((now >= 320 && now < 345)) || ((now >= 550 && now < 835)) || ((now >= 950 && now < 1010))
}

count_log_lines() {
	if [[ -f "$DEPLOY_LOG" ]]; then
		wc -l <"$DEPLOY_LOG" | tr -d ' '
	else
		echo 0
	fi
}

require_root
if in_quiet_window; then
	exit 0
fi

mkdir -p "$LOG_DIR" "$STATE_DIR"
# 이 스크립트끼리 겹쳐 돌지 않게 한다(배포 한 번이 5분을 넘는다). deploy.sh의 잠금(deploy.lock)과는 별개다.
exec 8>"$STATE_DIR/auto-deploy.lock"
flock -n 8 || exit 0
# 다른 배포·비밀번호 교체·DB 복원이 진행 중이면 다음에 본다.
flock -n "$LOG_DIR/deploy.lock" true || exit 0

repo_git fetch --quiet
head_sha="$(repo_git rev-parse HEAD)"
target="$(repo_git rev-parse '@{u}')"
if [[ "$head_sha" == "$target" ]]; then
	exit 0
fi

# 이 커밋은 이미 실패해서 사람이 볼 때까지 두기로 했다.
if [[ -f "$SKIP_FILE" && "$(cat "$SKIP_FILE")" == "$target" ]]; then
	exit 0
fi

# 이 커밋의 이미지가 아직 없으면(빌드 중이거나 빌드 실패) 기다린다. 공개 이미지라 로그인 없이 확인된다.
if ! docker manifest inspect "$REGISTRY_IMAGE:$target" >/dev/null 2>&1; then
	exit 0
fi

PING_URL="$(env_value HEALTHCHECK_DEPLOY_URL)"
before="$(count_log_lines)"
say "새 커밋 $(repo_git rev-parse --short "$target") 배포 시작(서버: $(repo_git rev-parse --short HEAD))"
rc=0
output="$("$(dirname "$0")/deploy.sh" 2>&1)" || rc=$?
after="$(count_log_lines)"

if ((after <= before)); then
	# deploy.sh가 결과를 기록하기 전에 멈췄다(서버 저장소에 커밋하지 않은 변경, 끝나지 않은 DB 복원 등).
	# 원인이 풀리면 다음 실행에서 다시 한다.
	say "deploy.sh가 기록 없이 끝났습니다(종료 코드 $rc). 출력:"
	echo "$output" | tail -n 10
	exit 1
fi

record="$(tail -n 1 "$DEPLOY_LOG")"
status="$(echo "$record" | awk '{print $2}')"
case "$status" in
SUCCESS)
	rm -f "$SKIP_FILE"
	say "배포 성공: $record"
	heartbeat "$PING_URL" ok
	;;
FAIL_IMAGE)
	# 이미지 확인은 통과했는데 받기에 실패했다. 일시적일 수 있어 같은 커밋을 다음 실행에서 다시 한다.
	say "이미지를 받지 못해 다음에 다시 시도합니다: $record"
	exit 1
	;;
*)
	echo "$target" >"$SKIP_FILE"
	say "배포 실패($status). 새 커밋이 오거나 사람이 deploy.sh를 실행할 때까지 이 커밋은 다시 시도하지 않습니다: $record"
	echo "$output" | tail -n 15
	heartbeat "$PING_URL" fail "$record"
	exit 1
	;;
esac
