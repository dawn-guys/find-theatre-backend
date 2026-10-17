#!/usr/bin/env bash
# Caddy 설정(deploy/Caddyfile, Caddy 환경값)을 실행 중인 Caddy에 적용한다. deploy.sh는 앱만 바꾸므로 Caddy 설정이
# 바뀐 커밋을 받은 뒤에는 이 스크립트를 따로 실행한다.
# 순서: 새 설정 검사 → Caddy 다시 만들기 → 외부 응답 확인. 검사가 실패하면 실행 중인 Caddy는 그대로다.
# 사용: sudo deploy/apply-caddy.sh   (가이드: docs/docker/server-deploy-guide.md)
set -euo pipefail
source "$(dirname "$0")/lib.sh"

require_root
take_lock
require_no_pending_restore

# 1. 실행 중인 Caddy와 같은 이미지·설정 파일·환경값으로 검사만 한다(caddy-check 서비스).
echo "새 Caddy 설정을 검사합니다."
compose run --rm -T caddy-check ||
	die "Caddy 설정 검사에 실패했습니다. 실행 중인 Caddy는 바뀌지 않았습니다. 위 오류를 고친 뒤 다시 실행하세요."

# 2. 다시 만든다. 이때 몇 초 동안 외부 연결이 끊긴다.
compose up -d --no-deps --force-recreate caddy

# 3. 서버 안에서 도메인으로 HTTPS 요청을 보내 응답을 확인한다.
domain="$(compose exec -T caddy printenv APP_DOMAIN)"
https_code() {
	local code
	code="$(curl -sk -o /dev/null -w '%{http_code}' --max-time 5 --resolve "$domain:443:127.0.0.1" "https://$domain$1")" || true
	echo "${code:-000}"
}
for _ in $(seq 1 30); do
	[[ "$(https_code "$PUBLIC_CHECK_PATH")" == 200 ]] && break
	sleep 1
done

# 보호 규칙(인증·차단)이 하나라도 기대와 다르면 상태 확인·지표·API 문서가 외부에 열려 있을 수 있으므로 Caddy를 멈춘다.
# 설정 문법 검사를 통과해도 규칙 자체가 잘못됐을 수 있다. 공개 API가 200이 아닌 것은 앱 쪽 문제일 수 있어 경고만 한다.
protection_failed=0
expect() {
	local code
	code="$(https_code "$1")"
	echo "  $1 → $code (기대 $2)"
	[[ "$code" == "$2" ]] || protection_failed=1
}
echo "외부 응답 확인(https://$domain):"
expect /actuator/health 401          # 감시 계정 없이는 거부
expect /actuator 404
expect /actuator/env 404
expect /actuator/health/liveness 404 # health 하위 경로도 막는다
expect /actuator/prometheus 404      # 지표는 서버 안의 수집 프로그램만 읽는다
expect /swagger-ui.html 401          # API 문서는 문서 계정 없이는 거부
expect /swagger-ui/index.html 401
expect /v3/api-docs 401
expect /v3/api-docs.yaml 401
expect /v3/api-docs/swagger-config 401
expect '/v3;x/api-docs' 400          # ';'로 경로 규칙을 비켜 가는 요청은 앱에 넘기지 않는다
if ((protection_failed)); then
	compose stop caddy
	die "보호 규칙이 기대와 달라 Caddy를 멈췄습니다(외부 연결 차단). 상태 확인·지표·API 문서가 외부에 열려 있었을 수 있습니다.
설정을 고친 뒤 다시 실행하거나, 이전 설정으로 돌아가려면 저장소를 이전 커밋으로 되돌린 뒤 다시 실행하세요(가이드 11장).
원인 확인: sudo deploy/compose.sh logs --tail 50 caddy"
fi
api_code="$(https_code "$PUBLIC_CHECK_PATH")"
echo "  $PUBLIC_CHECK_PATH → $api_code (기대 200)"
[[ "$api_code" == 200 ]] || echo "경고: 보호 규칙은 맞지만 공개 API가 200이 아닙니다. 앱 상태를 확인하세요(sudo deploy/compose.sh ps)." >&2
echo "완료: Caddy 설정을 적용했습니다. 계정으로 확인(비밀번호는 입력 요청이 나오면 넣는다):"
echo "  curl -u <감시 계정> https://$domain/actuator/health"
echo "  curl -u <문서 계정> -o /dev/null -w '%{http_code}\n' https://$domain/v3/api-docs   # 200"
