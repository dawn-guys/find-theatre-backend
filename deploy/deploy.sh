#!/usr/bin/env bash
# 코드 갱신 배포. 현재 브랜치를 원격과 맞추고, GitHub Actions가 만든 앱 이미지를 받아 띄운다.
# 앱이 정해진 시간 안에 응답하지 않으면 직전 이미지로 되돌리고 저장소도 직전 커밋으로 되돌린다.
# 사용: sudo deploy/deploy.sh   (가이드: docs/docker/server-deploy-guide.md)
# 결과는 /var/log/findtheatre/deploy.log에 한 줄씩 남는다.
set -euo pipefail
source "$(dirname "$0")/lib.sh"

IMAGE=findtheatre-app
APP_CONTAINER=findtheatre-app
REGISTRY_IMAGE=ghcr.io/dawn-guys/find-theatre-backend

require_root
take_lock
require_no_pending_restore
DEPLOY_LOG="$LOG_DIR/deploy.log"

branch="$(repo_git rev-parse --abbrev-ref HEAD)"
prev_sha="$(repo_git rev-parse --short HEAD)"
new_sha="$prev_sha"

# 결과 한 줄: 시각, 결과, 브랜치, 이전 커밋 -> 배포한 커밋, 설명
record() {
	local line
	line="$(date '+%Y-%m-%dT%H:%M:%S%z') $1 $branch $prev_sha -> $new_sha ${2:-}"
	echo "$line" >>"$DEPLOY_LOG"
	echo "$line"
}

if ! repo_git diff --quiet || ! repo_git diff --cached --quiet; then
	die "서버 저장소에 커밋하지 않은 변경이 있습니다(git status로 확인). 서버에서는 파일을 고치지 않는다."
fi

repo_git fetch --quiet
target="$(repo_git rev-parse '@{u}')"

# 새 스키마 스크립트가 있으면 멈춘다. 이미지를 되돌려도 DB는 되돌아가지 않으므로 사람이 백업 후 적용한다.
new_sql="$(repo_git diff --name-only "$prev_sha" "$target" -- 'docs/sql/[0-9]*.sql')"
if [[ -n "$new_sql" ]]; then
	new_sha="$(repo_git rev-parse --short "$target")"
	record STOP_SCHEMA "스키마 스크립트: $(echo "$new_sql" | tr '\n' ' ')"
	die "스키마 변경이 있습니다. 가이드의 '스키마 변경이 있는 배포' 절차로 적용한 뒤 다시 실행하세요."
fi

# 지금 실행 중인 앱 이미지를 previous로 보관한다. 첫 배포라 컨테이너가 없으면 되돌릴 이미지가 없다.
# 저장소를 바꾸기 전에 해서, 여기서 멈추면 서버에 아무것도 바뀌지 않게 한다.
# containerd 이미지 저장소에서는 태그를 새 빌드가 가져가는 순간 이전 이미지를 ID로도 찾을 수 없다.
# 실행 중인 컨테이너가 쓰고 있어도 마찬가지라서, 누가 up 없이 build만 하면 되돌릴 이미지가 사라진다.
running_image="$(docker inspect --format '{{.Image}}' "$APP_CONTAINER" 2>/dev/null || true)"
if [[ -n "$running_image" ]]; then
	if ! docker image inspect "$running_image" >/dev/null 2>&1; then
		die "실행 중인 앱의 이미지($running_image)가 이미지 목록에 없어 되돌릴 이미지로 보관할 수 없습니다.
컨테이너를 띄운 뒤 누가 앱 이미지를 다시 빌드한 경우입니다. 현재 이미지로 앱을 다시 띄운 뒤 배포를 다시 실행하세요:
  sudo deploy/compose.sh up -d --no-build --force-recreate app"
	fi
	docker tag "$running_image" "$IMAGE:previous"
fi

# 서버에서 빌드하지 않고, GitHub Actions가 이 커밋으로 만든 이미지를 받는다(태그는 커밋 해시 전체).
# 저장소를 바꾸기 전에 받아서, 여기서 멈추면 서버에 아무것도 바뀌지 않게 한다.
remote_image="$REGISTRY_IMAGE:$target"
if ! docker pull --quiet "$remote_image" >/dev/null; then
	new_sha="$(repo_git rev-parse --short "$target")"
	record FAIL_IMAGE "이미지를 받지 못함. 빌드(Actions)가 아직 끝나지 않았거나 실패. 저장소·앱 그대로"
	die "이 커밋의 이미지를 받지 못했습니다. GitHub의 Actions 탭에서 빌드가 성공했는지 확인한 뒤 다시 실행하세요."
fi

# 서버에서 만든 추적되지 않는 파일이 새 커밋의 파일과 겹치면 git이 병합을 거부한다. 이때 저장소와 앱은 그대로다.
if ! repo_git merge --ff-only --quiet "$target"; then
	new_sha="$(repo_git rev-parse --short "$target")"
	record FAIL_PULL "원격 커밋을 받지 못함. 저장소·앱 그대로"
	die "원격 커밋을 받지 못했습니다. 위 git 메시지를 보고, 서버에서 만든 파일(git status의 ??)을 옮긴 뒤 다시 실행하세요."
fi
new_sha="$(repo_git rev-parse --short HEAD)"
echo "배포: $branch $prev_sha -> $new_sha"

rollback_repo() {
	repo_git reset --quiet --hard "$prev_sha"
}

# 받아 둔 이미지를 앱 이미지 이름으로 붙인다. 실패하면 저장소만 되돌리고 실행 중인 앱은 그대로다.
if ! docker tag "$remote_image" "$IMAGE:latest"; then
	rollback_repo
	record FAIL_IMAGE "이미지 태그 지정 실패. 실행 중인 앱은 바뀌지 않았고 저장소를 $prev_sha로 되돌림"
	exit 1
fi
# 커밋 해시 태그는 더 필요 없다. 지우지 않으면 배포마다 이미지 이름이 쌓인다(이미지 자체는 latest 태그로 남는다).
docker rmi "$remote_image" >/dev/null || true

if compose up -d --no-build app && app_ready; then
	record SUCCESS
	# 태그가 없어진 이전 이미지를 지운다(previous 태그가 붙은 직전 이미지는 남는다).
	docker image prune -f >/dev/null
	exit 0
fi

# 스택 트레이스 끝부분만 보면 원인이 잘리므로 ERROR·예외·Caused by 줄만 골라 보여준다.
echo "새 버전의 상태 확인이 ${HEALTH_TIMEOUT}초 안에 UP(200)이 되지 않았습니다. 로그의 오류 줄:" >&2
compose logs --no-log-prefix --tail 500 app 2>/dev/null \
	| grep -E ' ERROR |^[a-zA-Z_$.]+(Exception|Error)(: |$)|^Caused by: ' | tail -15 >&2 || true
echo "전체 로그: sudo deploy/compose.sh logs --tail 200 app" >&2

if [[ -z "$running_image" ]]; then
	record FAIL "새 버전 확인 실패. 되돌릴 이전 이미지가 없음"
	exit 1
fi

docker tag "$IMAGE:previous" "$IMAGE:latest"
rollback_repo
if compose up -d --no-build --force-recreate app && previous_app_ready; then
	record ROLLBACK "새 버전 확인 실패. 이전 이미지와 $prev_sha로 되돌림"
	exit 1
fi
record ROLLBACK_FAILED "새 버전 확인 실패 후 이전 이미지로도 확인 실패. 가이드의 '복구가 실패했을 때'를 보세요"
exit 2
