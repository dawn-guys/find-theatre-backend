# 서버 배포 가이드

개발 서버(이후 운영 서버)에 배포하고, 문제가 생겼을 때 복구하는 방법이다. 처음부터 읽기보다 상황에 맞는 섹션을 찾아 쓴다. **"1. 먼저 읽을 규칙"은 서버 작업 전에 한 번 읽는다.**

- 서버 명령은 모두 서버에 SSH로 접속해 저장소 경로에서 실행한다(`cd /opt/findtheatre/repo`).
- 스크립트의 오류 메시지가 "가이드의 '…'"라고 하면 이 문서의 같은 이름 섹션을 본다.
- 계획과 결정 근거는 `04-dev-server-plan.md`, 환경변수 목록은 `configuration.md`, 스키마 스크립트 규칙은 `../sql/README.md`, 감시 도구와 성능 측정 설명·수치 기준은 `monitoring.md`.

## 0. 서버 구성 한눈에

| 항목 | 값 |
| --- | --- |
| 저장소 | `/opt/findtheatre/repo` (clone한 사용자 소유, GitHub 읽기 전용 배포 키) |
| 환경 파일 | `/etc/findtheatre/app.env` (root, 권한 `600`). 비밀값이 있다. 내용을 화면·채팅에 출력하지 않는다 |
| 컨테이너 | `findtheatre-app`(앱), `findtheatre-postgres`(PostGIS), `findtheatre-redis`(Valkey), `findtheatre-caddy`(HTTPS), `findtheatre-alloy`(지표 수집) |
| 외부 공개 | Caddy의 80·443만. 앱·DB·Valkey 포트는 서버 밖에서 접속할 수 없다 |
| 배포 기록 | `/var/log/findtheatre/deploy.log` (한 줄에 시각, 결과, 브랜치, 이전 커밋 → 새 커밋) |
| 백업 | `/var/backups/findtheatre/findtheatre-YYYYMMDD-HHMMSS.dump`, 매일 03:30, 7개 보관. 기록은 `/var/log/findtheatre/backup.log` |
| 예약 작업 | `/etc/cron.d/findtheatre` (백업 03:30, 동기화 확인 08:30, 자동 배포 5분마다). KOPIS 동기화는 앱 안의 스케줄러가 한다 |
| 감시 | 외부 접속 감시 UptimeRobot("14."), 지표 대시보드 Grafana Cloud("12."), 백업·동기화 신호 Healthchecks.io("13."). 모두 무료 요금제 |
| 상태 확인 | `https://<도메인>/actuator/health` (외부에서는 감시 계정 필요, "11. 감시 계정과 Caddy 설정"). 앱 안에서는 인증 없이 `http://localhost:8080/actuator/health` |
| API 문서 | `https://<도메인>/swagger-ui.html` (외부에서는 문서 계정 필요, "11. 감시 계정과 Caddy 설정"의 'API 문서 계정') |

**환경별 차이**

| 항목 | 개발 서버 | 운영 서버 |
| --- | --- | --- |
| 도메인 | `showmoa-dev.duckdns.org` | 05에서 정함 |
| VM | GCP e2-medium(4GB + 스왑 2GB), `34.22.88.208` | 05에서 정함(같은 VM에 두지 않는다. 04 5단계) |
| 배포 브랜치 | `main` | 05에서 정함 |
| KOPIS 동기화 | 매일 06:00 | 매일 04:00 |
| 프론트 주소 | `https://showmoa.vercel.app` | 05에서 정함 |

## 1. 먼저 읽을 규칙

- **Compose 명령은 `sudo deploy/compose.sh …`로만 실행한다.** 일반 `docker compose`는 서버 환경 파일과 서버 설정을 읽지 않는다. `sudo`를 빼면 셸 환경변수와 겹쳐 DB 비밀번호가 어긋날 수 있다.
- **저장소의 추적 파일을 서버에서 고치지 않는다.** 바꿀 것은 PR로 main에 넣고 배포한다. 서버에 커밋하지 않은 변경이 있으면 `deploy.sh`가 멈춘다. 환경 파일(`/etc/findtheatre/app.env`)은 저장소 밖이라 예외이며, "8. 환경 파일 값 바꾸기" 절차로 고친다.
- **`sudo deploy/compose.sh build app`만 따로 실행하지 않는다.** 다시 빌드하면 실행 중인 앱의 이미지를 찾을 수 없게 돼, 다음 배포가 되돌릴 이미지를 보관하지 못하고 멈춘다(04 6단계 ⑤). 빌드가 필요하면 `deploy.sh`를 쓴다.
- **새벽 동기화 중에는 배포·재기동·비밀번호 교체를 하지 않는다.** 개발 서버는 05:50부터, 그날 동기화가 끝났다는 로그를 확인할 때까지다. 앱이 다시 시작되면 진행 중인 동기화가 기록 없이 끊기고, 06:00에 앱이 뜨는 중이면 그날 실행을 건너뛴다. 실행 시간 한도(110분)는 새 호출을 막는 기준일 뿐이라 끝나는 시각이 정해져 있지 않다. 아래 명령에 `완료`·`일부 실패`·`중단` 중 하나(또는 `Unexpected error`)가 나오면 끝난 것이다. 08:00이 지나도 아무 줄이 없으면 배포하지 말고 원인을 먼저 본다.

  ```bash
  sudo deploy/compose.sh logs --since "$(TZ=Asia/Seoul date +%F)T06:00:00+09:00" app \
    | grep -E "KOPIS 일일 동기화 (완료|일부 실패|중단)|Unexpected error occurred in scheduled task"
  ```

- **03:30 전후 몇 분(백업)도 피한다.**
- **배포하면 앱 로그가 사라진다**(앱 컨테이너를 새로 만들기 때문). 로그에서 확인할 것(동기화 결과 등)은 배포 전에 뽑아 둔다.
- **서비스가 멈추는 작업(비밀번호 교체, DB 복원, 브랜치 전환)은 프론트 담당에게 시각을 미리 알린다.**
- **비밀값은 출력하지 않는다.** 환경 파일을 확인할 때는 키 이름과 값 길이만 본다: `sudo awk -F= '/^[A-Z]/ {print $1, length($2)}' /etc/findtheatre/app.env`

## 2. 평소 배포

main에 PR이 병합되면 **서버가 5분마다 확인해서 자동으로 배포한다**(`deploy/auto-deploy.sh`, cron). 스키마 변경이 없는 배포는 사람이 할 일이 없다.

- 서버 커밋이 원격 main과 같으면 아무것도 하지 않는다. 새 커밋이 있어도 그 커밋의 이미지가 아직 없으면(GitHub Actions 빌드 중) 기다린다.
- **예약 작업 시간대에는 배포하지 않는다**: 03:20~03:45(백업), 05:50~08:35(KOPIS 동기화와 결과 확인), 09:50~10:10(일일 알림 생성). 이 시간에 병합한 변경은 시간대가 끝난 뒤 첫 실행에서 배포된다.
- 자동 배포는 cron 파일이 서버에 설치돼 있어야 돈다. `cat /etc/cron.d/findtheatre`에 `auto-deploy.sh` 줄이 있는지 본다(없으면 "13."의 설치 명령).
- 결과는 `deploy.log`(`deploy.sh`가 남김)와 `auto-deploy.log`(자동 배포가 남김)에서 본다. 아무 일도 안 한 실행은 기록하지 않는다.

  ```bash
  sudo tail -n 20 /var/log/findtheatre/auto-deploy.log
  ```

- 배포가 실패하면(`STOP_SCHEMA`, `ROLLBACK` 등) 그 커밋은 자동으로 다시 시도하지 않는다. 원인을 해결한 뒤 아래처럼 직접 실행하거나, 새 커밋이 오면 자동 배포가 다시 시작한다.
- 병합했는데 서버가 안 바뀌면 순서대로 본다: 위 시간대인가 → GitHub Actions 탭에서 빌드가 성공했나 → `auto-deploy.log`에 실패 기록이 있나.

**직접 배포해야 할 때**: 스키마 변경("3."), 자동 배포가 실패한 커밋을 고친 뒤, 지금 바로 반영해야 할 때. 자동 배포와 같은 잠금을 써서 동시에 돌지 않는다.

```bash
cd /opt/findtheatre/repo
sudo deploy/deploy.sh
```

- `deploy.sh`가 하는 일: 원격 커밋 받기 → 새 번호 SQL이 있으면 멈춤 → 실행 중인 이미지를 `previous`로 보관 → 빌드 → 앱 교체 → 판정(앱 안에서 상태 확인이 200 `UP`, 즉 DB·Valkey까지 연결됨) → 실패하면 이전 이미지와 이전 커밋으로 되돌림. 되돌린 이전 버전이 상태 확인 경로가 생기기 전 것이면 예전 방식(API 문서 + 연결 확인)으로 판정한다.
- `deploy.sh`는 앱만 바꾼다. **Caddy 설정(`deploy/Caddyfile`, `docker-compose.server.yml`의 caddy)이 바뀐 커밋**은 아래 "Caddy 설정이 바뀐 커밋 배포"를 따른다.

**Caddy 설정이 바뀐 커밋 배포**

Caddy를 앱보다 먼저 바꿔야 해서 코드를 직접 받는다. 그러면 `deploy.sh`는 받은 뒤의 커밋을 "이전 커밋"으로 기록하므로 번호 SQL 검사(`STOP_SCHEMA`)가 비고, 실패해도 저장소를 되돌리지 않는다. 그래서 받기 전에 이전 커밋을 적고 SQL을 직접 확인한다.

```bash
cd /opt/findtheatre/repo
git fetch
git rev-parse --short HEAD                                       # 이전 커밋. 적어 둔다
git diff --name-only HEAD '@{u}' -- 'docs/sql/[0-9]*.sql'        # 비어 있어야 한다. 나오면 "3." 절차를 먼저
git pull --ff-only
sudo deploy/apply-caddy.sh                                       # 실패하면 여기서 멈춘다(앱 배포 안 함)
sudo deploy/deploy.sh
```

- `apply-caddy.sh`가 실패하면: 설정을 고치거나, 저장소를 이전 커밋으로 되돌리고(`git reset --hard <이전 커밋>`) `sudo deploy/apply-caddy.sh`를 다시 실행해 이전 Caddy 설정으로 돌아간다.
- **이전 커밋에 `apply-caddy.sh`가 없으면**(상태 확인·감시 계정을 처음 들이는 전환, 서버 `4f6ee64` 이전): 먼저 실행 중인 앱이 상태 확인 경로가 없는 이전 앱인지 확인한다. 아래 첫 명령이 `401`이면 이전 앱이다. 그때만 저장소를 되돌리고 기존 명령으로 이전 Caddy를 다시 만든다.

  ```bash
  sudo deploy/compose.sh exec -T app curl -s -o /dev/null -w '%{http_code}\n' http://localhost:8080/actuator/health   # 401이어야 한다
  git reset --hard <이전 커밋>
  sudo deploy/compose.sh up -d --no-deps --force-recreate caddy
  ```

  첫 명령이 `200`이면 새 앱이 떠 있는 것이다. 이때 이전 Caddy 설정으로 돌아가면 상태 확인과 지표가 외부에 공개되므로 되돌리지 않는다. Caddy는 멈춘 채로 두고 새 설정을 고쳐 `apply-caddy.sh`를 다시 실행한다.
- `deploy.sh`가 `ROLLBACK`이면: 이미지는 이전 것으로 돌아갔지만 저장소와 Caddy는 새 커밋에 있다. 이전 상태로 맞추려면 `git reset --hard <이전 커밋>` → `sudo deploy/apply-caddy.sh`. 새 Caddy 설정이 이전 앱과 함께 동작해도 되는 변경(예: 경로 차단 추가)이면 그대로 두고 원인을 고쳐 다시 배포한다.
- 걸리는 시간: 코드가 바뀌면 1~2분, 실패해서 되돌리면 최대 약 4분.
- 끝나면 결과를 확인한다.

  ```bash
  tail -1 /var/log/findtheatre/deploy.log
  curl -s -o /dev/null -w '%{http_code}\n' https://showmoa-dev.duckdns.org/api/performances/areas   # 서버 밖(내 PC)에서, 200
  ```

**`deploy.log` 결과**

| 결과 | 뜻 | 서비스 | 할 일 |
| --- | --- | --- | --- |
| `SUCCESS` | 새 버전이 떠서 판정을 통과했다 | 새 버전 | 없음 |
| `STOP_SCHEMA` | 새 번호 SQL이 있어 아무것도 바꾸지 않고 멈췄다 | 그대로 | "3. 스키마 변경이 있는 배포" |
| `FAIL_PULL` | 원격 커밋을 받지 못했다(서버에서 만든 파일과 겹침 등) | 그대로 | "4. 실패와 복구" |
| `FAIL_BUILD` | 빌드 실패. 저장소를 이전 커밋으로 되돌렸다 | 그대로 | 코드를 고쳐 다시 PR |
| `ROLLBACK` | 새 버전이 판정에 실패해 이전 이미지·이전 커밋으로 되돌렸다 | 이전 버전 | "4. 실패와 복구" |
| `FAIL` | 새 버전이 판정에 실패했고 되돌릴 이전 이미지가 없다(첫 배포) | 멈춤 | "4-1. 복구가 실패했을 때" |
| `ROLLBACK_FAILED` | 되돌린 이전 버전도 판정에 실패했다 | 멈춤 | "4-1. 복구가 실패했을 때" |

## 3. 스키마 변경이 있는 배포

`deploy.sh`가 `STOP_SCHEMA`로 멈췄을 때다. 자동 배포는 이런 커밋을 배포하지 않고 `auto-deploy.log`에 실패로 남긴 뒤 멈추므로, 아래 절차로 사람이 처리한다. 이미지는 되돌릴 수 있어도 DB는 되돌아가지 않으므로, 사람이 백업한 뒤 SQL을 적용한다. **SQL 작성 규칙과 이전 앱과의 호환성은 PR에서 먼저 확인한다**(`../sql/README.md`). 컬럼 삭제·이름 변경·`NOT NULL` 추가처럼 이전 앱이 새 스키마에서 동작하지 않는 변경이면, 배포가 실패했을 때 이미지만 되돌려서는 복구되지 않는다(4-1).

1. 지금 상태를 적어 둔다(작업 메모나 PR 댓글). 실패했을 때 되돌릴 기준이다.

   ```bash
   cd /opt/findtheatre/repo
   git rev-parse --short HEAD                              # 이전 커밋
   sudo docker inspect --format '{{.Image}}' findtheatre-app   # 지금 앱 이미지
   ```

2. 백업하고, 출력된 파일 이름을 적어 둔다.

   ```bash
   sudo deploy/backup.sh
   ```

3. 코드를 받고, 적용할 SQL을 확인한다. `deploy.log`의 `STOP_SCHEMA` 줄에 나온 파일과 같아야 한다.

   ```bash
   git pull --ff-only
   git diff --name-only <1번의 이전 커밋> HEAD -- 'docs/sql/[0-9]*.sql'
   ```

4. 번호 순서대로 하나씩 적용한다. 종료 코드가 0이 아니면 그 파일은 아무것도 적용되지 않은 것이다. 멈추고 원인을 해결한다.

   ```bash
   f=002_예시.sql
   sudo deploy/compose.sh cp docs/sql/$f postgres:/tmp/$f
   sudo deploy/compose.sh exec -T postgres sh -c "psql -v ON_ERROR_STOP=1 --single-transaction -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" -f /tmp/$f"
   echo "종료 코드 $?"
   ```

5. `../sql/README.md`의 적용 기록 표에 남긴다(다음 PR로).
6. 배포한다.

   ```bash
   sudo deploy/deploy.sh
   ```

**3번에서 직접 받았으므로 `deploy.sh`가 기록하는 이전 커밋은 이미 새 커밋이다.** 그래서 여기서 판정에 실패해 `ROLLBACK`이 나와도 **코드(저장소)는 새 커밋에 남고, 이미지만 이전 것으로 돌아간다.** DB도 새 스키마로 남는다.

- 이전 앱이 새 스키마에서 동작하면(컬럼·인덱스 추가 등) 서비스는 이전 버전으로 계속된다. 원인을 고쳐 다시 배포한다.
- 저장소도 이전 커밋으로 맞춰 두려면 `git reset --hard <1번의 이전 커밋>`. 다음 `deploy.sh`가 다시 새 커밋을 받는다.
- 이전 앱도 뜨지 않으면(`ROLLBACK_FAILED`) "4-1. 복구가 실패했을 때".

## 4. 실패와 복구

**`FAIL_PULL`**: 서버에서 만든 파일이 새 커밋의 파일과 겹쳐 git이 거부했다. 저장소와 앱은 그대로다.

```bash
git status --short     # ?? 로 표시된 파일 확인
```

그 파일을 저장소 밖으로 옮긴 뒤(지우기 전에 무엇인지 확인) `sudo deploy/deploy.sh`를 다시 실행한다.

**`ROLLBACK`**: 서비스는 이전 버전으로 돌아왔다. 스크립트가 출력한 오류 줄(`ERROR`, 예외, `Caused by`)로 원인을 보고, 코드나 환경 파일을 고친 뒤 다시 배포한다. 판정 실패의 흔한 원인:

- 환경 파일에 새로 필요한 변수가 없다 → `configuration.md` 확인 후 "8. 환경 파일 값 바꾸기"
- 새 번호 SQL 없이 엔티티만 바뀌었다(`Schema-validation: missing column` 등) → SQL을 추가하는 PR
- 앱은 떴지만 DB·Valkey 연결 확인 요청이 5xx다 → 비밀번호·연결 설정

**"실행 중인 앱의 이미지가 이미지 목록에 없어" 로 멈춤**: 누군가 앱을 띄운 뒤 `build`만 다시 한 경우다. 아무것도 바뀌지 않았다. 안내대로 지금 이미지로 앱을 다시 띄운 뒤 배포를 다시 실행한다.

```bash
sudo deploy/compose.sh up -d --no-build --force-recreate app
sudo deploy/deploy.sh
```

**"다른 배포가 진행 중입니다"**: 다른 사람이 배포 중이다. 끝나기를 기다린다.

### 4-1. 복구가 실패했을 때

`ROLLBACK_FAILED` 또는 `FAIL`이면 서비스가 멈춘 상태다. **DB 복원부터 하지 않는다.** 대부분은 설정·연결·이미지 문제이고, DB 복원은 백업 이후 데이터를 잃는다. 아래 순서로 원인을 좁힌다.

1. 앱 로그의 오류 줄을 본다.

   ```bash
   sudo deploy/compose.sh logs --no-log-prefix --tail 500 app | grep -E ' ERROR |Exception|Caused by' | tail -20
   ```

2. **설정**: 최근에 환경 파일을 바꿨다면 그 값이 원인일 가능성이 크다. 백업 파일(`/etc/findtheatre/app.env.bak-*`)과 키 이름·길이를 비교한다(값은 출력하지 않는다). 비밀번호 교체 도중이었다면 "7. 비밀번호 교체"의 "중단됐을 때".
3. **연결**: DB·Valkey 컨테이너가 healthy인지 본다. 아니면 그 컨테이너 로그를 본다(디스크 부족 등).

   ```bash
   sudo deploy/compose.sh ps
   sudo deploy/compose.sh logs --tail 50 postgres
   df -h /
   ```

4. **이미지**: 보관된 이미지를 본다. `previous`가 있으면 그것으로 직접 띄워 볼 수 있다.

   ```bash
   sudo docker image ls findtheatre-app
   sudo docker tag findtheatre-app:previous findtheatre-app:latest
   sudo deploy/compose.sh up -d --no-build --force-recreate app
   ```

5. **DB**: 로그가 DB 자체의 손상(읽기 오류 등)을 가리키면 "6. 백업과 복원"의 "백업으로 서비스 DB 되돌리기"로 넘어간다. 이전 앱과 호환되지 않는 스키마 변경을 이미 적용해 어느 앱 버전도 뜨지 않는 경우는 같은 섹션의 "스키마 변경 되돌리기" 절차를 따른다.

## 5. 로그 보기

| 볼 것 | 명령 |
| --- | --- |
| 앱 로그 최근 200줄 | `sudo deploy/compose.sh logs --tail 200 app` |
| 앱 로그 계속 보기 | `sudo deploy/compose.sh logs -f --tail 20 app` (Ctrl+C로 끝냄) |
| 앱 오류 줄만 | `sudo deploy/compose.sh logs --no-log-prefix app \| grep -E ' ERROR \|Caused by' \| tail -20` |
| 오늘 동기화 결과 | "1. 먼저 읽을 규칙"의 동기화 확인 명령 |
| 배포 기록 | `tail -20 /var/log/findtheatre/deploy.log` |
| 백업 기록 | `tail -20 /var/log/findtheatre/backup.log` |
| HTTPS·인증서 | `sudo deploy/compose.sh logs --tail 50 caddy` |

- 컨테이너 로그는 서비스마다 10MB × 3개까지만 남고, 컨테이너를 새로 만들면(배포, 환경 파일 변경) 사라진다.
- 인증서 발급 직후부터 외부 스캐너의 접속이 Caddy 로그에 남는 것은 정상이다.

## 6. 백업과 복원

**자동 백업**: 매일 03:30에 `backup.sh`가 `pg_dump` 파일을 만들고, 파일을 끝까지 읽을 수 있는지 확인한 뒤에만 남긴다. 7개를 보관하고 오래된 것은 지운다. 백업은 같은 서버 디스크에 있으므로 서버를 잃으면 함께 잃는다(서버 밖 보관은 미정 결정).

```bash
ls -lh /var/backups/findtheatre/          # 매일 하나씩 생기는지
tail -5 /var/log/findtheatre/backup.log   # 백업 완료 줄
```

**수동 백업**: 스키마 변경, 비밀번호 교체, DB 복원 전에 한다.

```bash
sudo deploy/backup.sh
```

**복원 확인(서비스에 영향 없음)**: 백업 파일을 임시 DB에 복원해 테이블별 행 수를 지금 DB와 비교하고 임시 DB를 지운다. 백업 직후에 실행하면 모두 같아야 한다(다르면 종료 코드 1).

```bash
sudo deploy/restore-test.sh /var/backups/findtheatre/findtheatre-YYYYMMDD-HHMMSS.dump
```

### 백업으로 서비스 DB 되돌리기

**최후의 수단이다.** 4-1의 1~4번으로 해결되지 않고, DB 자체가 손상됐거나 되돌릴 수 없는 스키마 변경을 적용했을 때만 쓴다.

**잃는 것과 바뀌는 것**

- 백업을 만든 시각 이후의 가입·찜·동기화 데이터가 서비스 DB에서 사라진다. 전환 직전까지의 데이터는 이름을 바꿔 남긴 이전 DB(`<DB명>_before_<시각>`)에 있다.
- **모든 사용자의 로그인이 풀린다.** DB를 과거로 돌리면 사용자 ID가 다시 쓰일 수 있다. 그래서 옛 토큰이 다른 계정에 연결되지 않도록 JWT 비밀키를 새로 만들고 Valkey를 비운다.
- 복원이나 전환 이후 `--abort`로 앱을 다시 시작하기 전에 웹 푸시 기기 토큰도 비운다. 사용자가 다시 로그인하면 토큰이 다시 등록된다.
- 전환하는 동안 외부 요청을 막는다. 격리 환경 시험에서는 26초였다(데이터가 적은 DB, 실제 서버에서는 처음 실행할 때 기록한다). 앱이 검증에 실패하면 판정을 기다리느라 약 3분 걸리고, 그 뒤에도 외부는 막힌 채로 남는다.

**하기 전에**

1. 백업 파일을 고른다. 백업을 만든 때의 앱 버전(스키마)과 지금 앱이 맞아야 한다. 스키마 변경을 되돌리려는 것이면 아래 "스키마 변경 되돌리기"를 따른다.

   ```bash
   ls -lh /var/backups/findtheatre/
   ```

2. 그 백업을 서비스 영향 없이 확인한다: `sudo deploy/restore-test.sh <백업 파일>` (복원이 끝까지 되는지)
3. 동기화·백업 시간을 피하고 프론트 담당에게 알린다.

**실행**

```bash
cd /opt/findtheatre/repo
sudo deploy/restore-db.sh /var/backups/findtheatre/findtheatre-YYYYMMDD-HHMMSS.dump
```

백업 시각·크기와 경고를 보여 준 뒤 DB 이름을 입력해야 진행한다. 스크립트가 하는 일:

| 순서 | 하는 일 | 여기서 실패하면 |
| --- | --- | --- |
| 1 | 백업 목차 읽기, 남은 복원 DB(`<DB명>_restore_new`)가 없는지 확인, DB 이름 입력 | 아무것도 바뀌지 않음 |
| 2 | 새 DB에 복원하고 검사: 필요한 테이블, PostGIS 거리 계산, ID 시퀀스가 최대 ID 뒤에 있는지, 지금 DB와 스키마(컬럼·인덱스·제약·확장)가 같은지. 이 동안 서비스는 지금 DB로 계속된다 | 새 DB를 지움. 서비스 그대로 |
| 3 | 지금 DB를 한 번 더 백업 | 새 DB를 지움. 서비스 그대로 |
| 4 | Caddy·앱 중지 → JWT 비밀키 교체 → Valkey 비움 → 두 DB의 연결을 막고 끊은 뒤 이름 맞바꿈(이전 DB는 연결 차단 상태로 남김) | 외부 차단 유지. 아래 "복원이 중간에 멈췄을 때" |
| 5 | 기기 토큰 비움 → 앱을 띄워 내부에서만 확인(앱 응답, DB·Valkey 연결, 공연 목록, 지도 조회) → 통과하면 Caddy를 띄우고 도메인 응답 200 확인 | 앱 중지 및 외부 차단 유지. 앱 확인이 실패하면 앱 오류 줄을 보여 준다 |

- 스키마 비교에서 멈추면(`- 지금 DB, + 백업` 차이 출력, 전체는 `/var/log/findtheatre/restore-schema-diff.txt`) 백업과 지금 DB의 스키마가 다른 것이다. `--allow-schema-diff`는 두 경우에만 붙인다: 아래 "스키마 변경 되돌리기"에서 차이가 되돌리는 SQL의 변경뿐임을 확인했을 때, 그리고 지금 DB가 망가져 비교가 의미 없을 때. 붙여도 5번에서 앱이 뜨지 않으면 멈춘다.
- 지금 DB가 망가져 3번 백업이 안 되면 `--skip-current-backup`을 붙인다(전환 직전 데이터는 이전 DB에 남는다).

**스키마 변경 되돌리기**

번호 SQL을 적용한 뒤 그 변경이 잘못돼 이전 상태로 돌아가야 할 때다. 백업(변경 전)과 지금 DB(변경 후)의 스키마가 다른 것이 정상이라 기본 실행은 스키마 비교에서 멈춘다. 백업·앱 버전·차이를 확인한 뒤에만 `--allow-schema-diff`를 붙인다.

1. **백업**: "3. 스키마 변경이 있는 배포" 2번에서 SQL 적용 직전에 만든 백업을 쓴다. 그 뒤의 데이터는 서비스 DB에서 사라진다(이전 DB에는 남는다).
2. **앱 버전**: 저장소를 변경 전 커밋("3." 1번에서 적어 둔 이전 커밋)으로 맞추고, 앱 이미지도 그 커밋의 것으로 맞춘다.

   ```bash
   cd /opt/findtheatre/repo
   git reset --hard <변경 전 커밋>
   tail -3 /var/log/findtheatre/deploy.log
   ```

   - 마지막 배포 줄이 `<변경 전 커밋> -> <변경 커밋>`이면(결과가 `SUCCESS`·`ROLLBACK`·`ROLLBACK_FAILED` 중 무엇이든) `previous` 이미지가 변경 전 버전이다: `sudo docker tag findtheatre-app:previous findtheatre-app:latest`
   - 그 뒤에 다른 배포가 있었거나 확실하지 않으면 변경 전 커밋으로 이미지를 다시 빌드한다: `sudo deploy/compose.sh build app` (규칙 1의 예외. 복원 스크립트가 곧 이 이미지로 앱을 다시 만든다)
3. **차이 확인**: 옵션 없이 먼저 실행해 스키마 비교에서 멈추게 하고, 출력된 차이가 되돌리는 번호 SQL이 바꾼 것(그 SQL이 추가한 컬럼·인덱스 등)뿐인지 본다. 다른 차이가 있으면 백업이나 앱 버전이 맞지 않는 것이므로 멈추고 원인을 찾는다.

   ```bash
   sudo deploy/restore-db.sh <백업 파일>
   cat /var/log/findtheatre/restore-schema-diff.txt
   ```

4. **복원**: 차이가 맞으면 옵션을 붙여 다시 실행한다.

   ```bash
   sudo deploy/restore-db.sh --allow-schema-diff <백업 파일>
   ```

5. **끝난 뒤**: `../sql/README.md` 적용 기록에 되돌렸다고 남기고, 고친 SQL을 PR로 다시 올린다. 저장소가 변경 전 커밋에 있으므로 다음 `deploy.sh`는 그 번호 SQL을 다시 보고 `STOP_SCHEMA`로 멈춘다. 고친 SQL이 main에 들어간 뒤 "3. 스키마 변경이 있는 배포"로 진행한다.

**스크립트가 확인하지 않는 것**: 실제 계정 로그인, 찜 저장 같은 쓰기는 직접 확인한다. 모든 로그인이 풀렸으니 새로 로그인해서 본다.

**끝난 뒤**: 이전 DB는 연결이 막힌 채 남아 있다. 사라진 데이터를 살펴볼 일이 없다고 확인되면 지운다. 들여다봐야 하면 연결을 잠깐 허용한다.

```bash
# 목록
echo "select datname, datallowconn from pg_database" | sudo deploy/compose.sh exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d postgres'
# 지우기
echo 'DROP DATABASE "findtheatre_before_YYYYMMDD_HHMMSS"' | sudo deploy/compose.sh exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d postgres'
```

### 복원이 중간에 멈췄을 때

복원 스크립트는 진행 단계를 `/var/lib/findtheatre/restore.state`에 남긴다. SSH가 끊기거나 서버가 재시작돼도 이 파일이 남아 있으면, `deploy.sh`·`rotate-password.sh`·복원 스크립트가 모두 멈추고 이 섹션을 가리킨다. 외부 연결(Caddy)은 막힌 채로 둔다.

```bash
sudo cat /var/lib/findtheatre/restore.state   # phase= 줄을 본다
```

| `phase` | 상황 | 할 일 |
| --- | --- | --- |
| `staging` | 새 DB에 복원·검사하던 중. 서비스는 그대로 | `sudo deploy/restore-db.sh --abort` (새 DB를 지우고 정리) |
| `switching`, `verifying` | 전환 중이거나 앱 확인 중. 서비스가 멈춤 | `sudo deploy/restore-db.sh --abort` (DB를 복원 전으로 되돌리고, 앱 확인 후 외부를 연다) |
| `verified` | 확인은 끝났고 외부를 열기 직전 | `sudo deploy/restore-db.sh --finish` (확인 후 외부를 연다) 또는 복원을 취소하려면 `--abort` |

- `--abort`는 기록한 DB 번호(OID)로 복원 전 DB를 찾아 원래 이름으로 돌린다. 이름이 어디까지 바뀌었든 같은 명령으로 돌아온다. JWT 비밀키는 이미 바뀌었을 수 있어 로그인은 다시 해야 한다.
- `<DB명>_restore_new`가 기록에 없는 채로 남아 있으면 스크립트가 지우지 않고 멈춘다. 무엇인지 확인한 뒤 직접 지운다.
- `--abort`도 앱 확인에 실패하면 외부를 막은 채 멈춘다. 그때는 4-1의 1~4번으로 원인을 본다.

## 7. 비밀번호 교체

DB 또는 Valkey 비밀번호를 새 무작위 값으로 바꾼다. 새 값은 화면에 나오지 않고 환경 파일에만 쓰인다.

| 대상 | 명령 | 걸린 시간(격리 환경 시험) | 영향 |
| --- | --- | --- | --- |
| DB | `sudo deploy/rotate-password.sh db` | 23초 | 그동안 서비스가 멈춘다 |
| Valkey | `sudo deploy/rotate-password.sh redis` | 27초 | 그동안 서비스가 멈춘다. Valkey가 비워져 refresh 토큰·메일 인증코드·OAuth 교환 코드가 사라진다. 이미 발급된 access token은 만료(30분)될 때까지 계속 쓰이고, 그 뒤 다시 로그인해야 한다 |

개발 서버에서는 아직 실행해 보지 않았다(04 남은 작업 E). 실제 시간은 처음 실행할 때 기록한다.

1. 동기화·백업 시간을 피하고, 프론트 담당에게 시각을 알린다.
2. `sudo deploy/backup.sh`
3. 교체 명령을 실행하고 `완료: 앱이 새 비밀번호로 DB·Valkey에 연결됐습니다`를 확인한다. Valkey를 교체하면 웹 푸시 기기 토큰도 비우며 사용자가 다시 로그인하면 토큰이 다시 등록된다. 토큰 정리 경고가 나오면 함께 출력된 명령으로 직접 비운다.
4. 서버 밖에서 API와 로그인을 확인한다.

**중단됐을 때**(SSH 끊김, Ctrl+C, 오류): 스크립트가 출력한 안내를 따른다. DB 교체 도중에 멈췄으면 **DB가 어느 비밀번호인지 단정하지 말고 같은 명령을 다시 실행한다.** 다시 실행하면 DB 비밀번호를 새로 정하고 환경 파일과 맞춘다(지금 비밀번호를 몰라도 된다). 성공한 뒤 안내에 나온 남은 파일(`app.env.new-…`, `app.env.bak-…`)을 지운다.

**앱이 정상으로 돌아오지 않았을 때**: 이전 환경 파일이 `app.env.bak-…`로 남아 있다. 앱 로그로 원인을 보고, DB는 같은 명령을 다시 실행해 맞추는 것이 가장 안전하다. 이전 파일로 덮어쓰면 DB 비밀번호와 어긋날 수 있다.

JWT 비밀키(`JWT_SECRET`)는 "8. 환경 파일 값 바꾸기"로 바꾼다. 바꾸면 이미 발급된 access·refresh 토큰이 서명 검증에 실패해 **모든 로그인이 즉시 풀린다.** 유출 의심 등으로 모든 사용자를 바로 로그아웃시켜야 하면 Valkey 교체만으로는 부족하고 JWT 비밀키도 바꾼다.

## 8. 환경 파일 값 바꾸기

프론트 주소(CORS·OAuth), 외부 서비스 키, JWT 비밀키처럼 앱만 읽는 값을 바꿀 때다. **DB·Valkey 비밀번호는 이 방법으로 바꾸지 않는다**(7). `DB_NAME`·`DB_USERNAME`은 바꾸지 않는다(이미 만든 DB와 어긋난다).

```bash
sudo cp -p /etc/findtheatre/app.env /etc/findtheatre/app.env.bak-$(date +%Y%m%d-%H%M%S)
sudo nano /etc/findtheatre/app.env
sudo awk -F= '/^[A-Z]/ {print $1, length($2)}' /etc/findtheatre/app.env   # 키 이름·길이만 확인
sudo deploy/compose.sh up -d --no-build --no-deps --force-recreate app
```

- 작성 규칙: 따옴표·`$`·공백을 쓰지 않는다. 예외는 `HEALTH_AUTH_HASH`·`SWAGGER_AUTH_HASH` 둘로, 작은따옴표로 감싼다("11."). CORS 주소 끝에 `/`를 붙이지 않는다(브라우저의 `Origin`에는 없다).
- 앱만 다시 만들므로 수십 초 멈춘다. 1분쯤 뒤 서버 밖에서 `/api/performances/areas`가 200인지 보고, 바꾼 기능을 직접 확인한다.
- `APP_DOMAIN`을 바꿨다면 `app` 대신 `caddy`도 다시 만들어야 하고 인증서를 새로 받는다.
- 확인이 끝나면 백업 파일을 지운다(비밀값이 들어 있다).

### 8-1. 웹 푸시 설정(Firebase 키와 프론트 주소)

1. 알림 기능이 포함된 버전을 처음 배포하기 전에 8절 절차에 따라 `/etc/findtheatre/app.env`를 백업하고 `APP_FRONT_BASE_URL=<프론트 주소>`를 반드시 넣는다. 주소 끝의 슬래시는 뺀다. 푸시를 사용하지 않는 서버에도 이 값이 필요하며 빠지면 앱이 시작되지 않는다.

2. 푸시를 사용할 서버는 Google Cloud 프로젝트에 Firebase Cloud Messaging API(`fcm.googleapis.com`)가 켜져 있고, 서비스 계정에 Firebase Cloud Messaging API 관리자 역할(`roles/firebasecloudmessaging.admin`)이 있는지 확인한다. 발송에 필요한 권한은 `cloudmessaging.messages.create`다. 이 권한이 없으면 앱이 시작되어 `FCM 활성` 로그가 나와도 실제 발송은 `403 PERMISSION_DENIED`로 실패한다. [FCM 서버 설정](https://firebase.google.com/docs/cloud-messaging/send/v1-api), [FCM IAM 역할](https://docs.cloud.google.com/iam/docs/roles-permissions/firebasecloudmessaging)

   ```bash
   gcloud projects add-iam-policy-binding '<프로젝트 ID>' \
     --member='serviceAccount:<서비스 계정 이메일>' \
     --role='roles/firebasecloudmessaging.admin'
   ```

3. 푸시를 사용할 서버에는 Firebase 키 디렉터리를 만들고 서비스 계정 JSON을 복사한다. 원본 경로는 서버에 전달받은 키 파일 경로로 바꾼다.

   ```bash
   sudo install -d -o root -g 10001 -m 750 /etc/findtheatre/firebase
   sudo install -o root -g 10001 -m 640 /안전한/경로/service-account.json /etc/findtheatre/firebase/service-account.json
   ```

4. 키를 설치한 서버는 `/etc/findtheatre/app.env`에 `FIREBASE_CREDENTIALS_PATH=/run/secrets/firebase/service-account.json`을 넣는다. 푸시를 사용하지 않는 서버는 키 디렉터리와 이 값을 비워 둔다. 설정을 마치면 앱을 다시 만들고 시작 로그를 확인한다.

   ```bash
   sudo deploy/compose.sh up -d --no-build --no-deps --force-recreate app
   sudo deploy/compose.sh logs --no-log-prefix --tail 100 app | grep -E 'FCM 활성 \(프로젝트 ID:|FCM 비활성\(로그 발송기\)'
   ```

   키를 설정한 서버는 Firebase 프로젝트 ID를, 로그 발송기를 쓰는 서버는 `FCM 비활성(로그 발송기)`를 확인한다.

## 9. 새 서버 준비

처음 한 번만 한다. 자세한 근거와 실제 기록은 04 3~5단계.

**클라우드 쪽**: VM 생성, 고정 외부 IP 예약(없으면 재시작 때 IP가 바뀐다), DNS(DuckDNS)가 그 IP를 가리킴, 방화벽은 22·80·443만 허용.

**서버 쪽**

1. Docker(Compose 플러그인 포함)와 cron을 설치한다. GCP Ubuntu 이미지에는 cron이 없다.

   ```bash
   sudo apt-get install -y cron && sudo systemctl enable --now cron
   systemctl is-active cron    # active
   ```

2. 읽기 전용 배포 키를 만들어 GitHub 저장소에 등록하고 `/opt/findtheatre/repo`에 clone한다(배포 키가 조직 정책으로 막혀 있으면 조직 admin에게 요청). 이 경로에 `.env`를 만들지 않는다.
3. 환경 파일 `/etc/findtheatre/app.env`를 만든다(root, `600`). `configuration.md`의 변수를 모두 넣는다. DB·Valkey 비밀번호와 JWT 비밀키는 서버에서 `openssl rand -hex 32`로 만들어 바로 파일에 쓴다. 메일 앱 비밀번호는 서버용으로 새로 발급한다. 감시 계정(`HEALTH_AUTH_USER`, `HEALTH_AUTH_HASH`)과 API 문서 계정(`SWAGGER_AUTH_USER`, `SWAGGER_AUTH_HASH`)은 "11. 감시 계정과 Caddy 설정"대로 만든다. 없으면 Compose가 실행되지 않는다.
4. DB·캐시만 먼저 띄우고 스키마를 적용한다. **`000_schema.sql` 다음에 `docs/sql/`의 번호 SQL을 번호 순서대로 모두 적용한다**(지금은 `001_wishlist_indexes.sql`까지). 적용 방법은 "3. 스키마 변경이 있는 배포"의 4번과 같다. `../sql/README.md` 적용 기록에 남긴다.

   ```bash
   cd /opt/findtheatre/repo
   sudo deploy/compose.sh up -d --wait postgres redis
   ls docs/sql/[0-9]*.sql      # 적용할 파일과 순서
   ```

5. (선택) 공연·극장 데이터를 기존 DB에서 복사한다. 비어 있으면 새벽 동기화가 이틀쯤 걸려 채운다(04 4단계).
6. 처음 띄운다. 이후 배포는 `deploy.sh`를 쓴다.

   ```bash
   sudo deploy/compose.sh up -d --build
   ```

7. 지표 수집 프로그램을 띄우고("12."), 예약 작업(백업, 동기화 확인)을 등록한다.

   ```bash
   sudo deploy/compose.sh up -d alloy
   sudo install -m 644 deploy/findtheatre.cron /etc/cron.d/findtheatre
   ```

**확인**

- [ ] 서버 밖에서 `https://<도메인>/api/performances/areas`가 200이고, `http://`는 `https://`로 넘어간다.
- [ ] 서버 밖에서 `https://<도메인>/v3/api-docs`가 계정 없이는 401, 문서 계정으로는 200이다.
- [ ] 서버 밖에서 `<IP>:8080`, `:5432`, `:6379` 접속이 실패한다.
- [ ] 앱 시작 로그에 활성 프로필(`dev`/`prod`)과 `KOPIS 키 확인 완료`가 있다.
- [ ] 다음 날 `/var/backups/findtheatre/`에 백업이 생기고, 다음 동기화가 `완료`로 끝난다.
- [ ] VM을 재부팅해도 네 컨테이너가 자동으로 다시 뜬다.

## 10. 배포 브랜치 바꾸기

서버가 따라가는 브랜치를 바꿀 때다(예: 배포 브랜치 → `main`). 서버의 로컬 브랜치가 옛 커밋이면 `deploy.sh`가 이미 적용한 SQL을 새 변경으로 보고 멈추므로, 로컬 브랜치를 원격과 맞춘 뒤 배포한다. **그런데 맞추고 나면 `deploy.sh`는 같은 커밋끼리 비교해 스키마 검사가 항상 통과한다.** 그래서 바꾸기 전에 지금 커밋과 새 브랜치 사이의 번호 SQL을 직접 비교한다.

```bash
cd /opt/findtheatre/repo
git status --short                 # 비어 있어야 한다
git fetch
git diff --name-only HEAD origin/main -- 'docs/sql/[0-9]*.sql'   # 비어 있어야 아래로 진행
```

- 비어 있으면 바꾸고 배포한다.

  ```bash
  git checkout -B main origin/main
  sudo deploy/deploy.sh
  ```

- 파일이 나오면 바꾸지 않는다. "3. 스키마 변경이 있는 배포"의 1·2번(기록, 백업)을 하고, 나온 SQL을 번호 순서대로 적용한 뒤 위 두 줄을 실행한다. 바꾸기 전이라 파일이 작업 폴더에 없으므로 원격 브랜치에서 꺼내 적용한다.

  ```bash
  f=002_예시.sql
  git show origin/main:docs/sql/$f > /tmp/$f
  sudo deploy/compose.sh cp /tmp/$f postgres:/tmp/$f
  sudo deploy/compose.sh exec -T postgres sh -c "psql -v ON_ERROR_STOP=1 --single-transaction -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" -f /tmp/$f"
  echo "종료 코드 $?"; rm /tmp/$f
  ```

## 11. 감시 계정과 Caddy 설정

외부 감시 서비스가 `https://<도메인>/actuator/health`를 볼 때 쓰는 계정이다. Caddy가 Basic 인증으로 확인하고, 계정이 없거나 틀리면 401이다. 그 밖의 `/actuator` 경로(지표 `/actuator/prometheus` 포함)는 외부에 404다. 배포 스크립트와 컨테이너 검사, 서버 안의 지표 수집 프로그램은 앱에 직접 요청하므로 이 인증을 거치지 않는다. 상태 확인은 GET과 HEAD를 받는다(외부 감시의 기본 요청이 HEAD).

**계정 만들기·바꾸기**

1. 비밀번호와 해시를 함께 만들어 환경 파일에 넣는다(한 줄). 비밀번호는 명령줄 인자로 넘기지 않는다. `sudo`는 명령줄 전체를 시스템 로그에 남기므로 `caddy hash-password --plaintext '<비밀번호>'`처럼 쓰지 않는다. 계정을 바꿀 때는 먼저 기존 `HEALTH_AUTH_` 두 줄을 지운다("8.").

   ```bash
   PW=$(openssl rand -hex 16); HASH=$(printf '%s\n' "$PW" | sudo docker run --rm -i caddy:2.11.4 caddy hash-password); if [[ $HASH == '$2a$'* && ${#HASH} -eq 60 ]]; then printf "HEALTH_AUTH_USER=monitor\nHEALTH_AUTH_HASH='%s'\n" "$HASH" | sudo tee -a /etc/findtheatre/app.env >/dev/null && echo "저장 완료. 감시 계정 비밀번호: $PW"; else echo "해시 생성 실패 - 저장하지 않음"; fi; unset PW HASH
   ```

2. 출력된 비밀번호는 팀 비밀번호 관리 도구와 감시 서비스 설정("14.")에만 둔다(채팅·문서에 남기지 않는다). 해시는 작은따옴표로 감싸여 들어간다(`$`가 들어 있어서 감싸지 않으면 Compose가 치환한다). 확인은 이름과 길이만 본다(해시는 따옴표 포함 62).

   ```bash
   sudo awk '/^HEALTH_AUTH_/{i=index($0,"="); print substr($0,1,i-1), length(substr($0,i+1))}' /etc/findtheatre/app.env
   ```

   손으로 해시를 만들 때 `caddy hash-password`가 묻는 비밀번호 칸에 붙여 넣으면 클립보드의 다른 내용이 섞여 `password length exceeds 72 bytes`가 날 수 있다. 위 한 줄을 쓴다.

3. 적용한다.

   ```bash
   cd /opt/findtheatre/repo
   sudo deploy/apply-caddy.sh
   ```

   `apply-caddy.sh`는 새 설정을 먼저 검사하고(실패하면 실행 중인 Caddy는 그대로), 통과하면 Caddy를 다시 만든 뒤 외부 응답을 확인한다: 상태 확인 무인증 401, `/actuator`·다른 Actuator 경로·health 하위 경로·지표 404, API 문서 무인증 401, 경로에 `;`가 있는 요청 400, 공개 API(`/api/performances/areas`) 200. Caddy를 다시 만드는 몇 초 동안 외부 연결이 끊긴다.
   - **보호 규칙(401·404·400)이 하나라도 다르면 Caddy를 멈춰 외부 연결을 막는다.** 상태 확인·지표·API 문서가 공개된 채로 두지 않기 위해서다. 설정을 고쳐 다시 실행하거나, "2. 평소 배포"의 "Caddy 설정이 바뀐 커밋 배포"대로 저장소를 이전 커밋으로 되돌린 뒤 다시 실행한다.
   - 공개 API만 200이 아니면 앱 쪽 문제일 수 있어 경고만 한다.

4. 감시 계정으로 확인한다. 비밀번호는 명령줄에 쓰지 않고, 입력 요청이 나오면 넣는다(셸 기록과 프로세스 목록에 남지 않게).

   ```bash
   curl -u monitor https://<도메인>/actuator/health    # → {"status":"UP"}
   ```

**API 문서 계정**

팀원이 서버의 API 문서(`https://<도메인>/swagger-ui.html`, `/v3/api-docs`)를 볼 때 쓰는 계정이다. 감시 계정과 따로 두어, 팀원에게 비밀번호를 나눠 주거나 바꿔도 외부 감시에는 영향이 없다. 계정이 없거나 틀리면 401이다. 브라우저로 열면 아이디·비밀번호 입력 창이 나온다. 로컬(`localhost:8080`)에는 Caddy가 없어 그대로 열린다.

- 만들기·바꾸기는 위 "계정 만들기·바꾸기"와 같다. 3번에서 넣는 값만 다르다. 원문 비밀번호는 팀 비밀번호 관리 도구에만 둔다.

  ```
  SWAGGER_AUTH_USER=<문서 계정 이름>
  SWAGGER_AUTH_HASH='$2a$14$...'
  ```

- 확인: `curl -u <문서 계정 이름> -o /dev/null -w '%{http_code}\n' https://<도메인>/v3/api-docs` → 200
- 바꾼 뒤에는 팀원에게 비밀번호를 받을 곳(팀 비밀번호 관리 도구)을 알린다. 브라우저가 이전 비밀번호를 기억하고 있으면 401이 계속 나오므로, 창을 모두 닫거나 시크릿 창으로 다시 연다.

**API 문서 계정을 처음 들이는 배포**: 이 계정이 생긴 커밋부터는 환경 파일에 `SWAGGER_AUTH_USER`·`SWAGGER_AUTH_HASH`가 없으면 Compose가 실행을 멈춘다(`deploy.sh`도 `apply-caddy.sh`도 동작하지 않는다). 그래서 **커밋을 받기 전에** 환경 파일에 값을 먼저 넣고, "2. 평소 배포"의 "Caddy 설정이 바뀐 커밋 배포"대로 배포한다. 값을 넣을 때는 "8. 환경 파일 값 바꾸기"의 앞 세 줄(백업, 편집, 키 이름·길이 확인)만 하고 앱은 다시 만들지 않는다. 이 값은 Caddy만 읽고, 배포 전의 Caddy는 읽지 않으므로 넣어 두기만 해서는 영향이 없다.

**상태 확인이 DOWN을 알리기까지 걸리는 시간**: DB가 멈추면 약 30초, Valkey가 멈추면 약 60초 뒤에 503 `DOWN`이 나온다(연결 대기 한도). 감시 서비스는 시간 초과도 실패로 보므로 알림은 온다. 더 빨리 알리려면 앱의 연결 대기 한도를 줄여야 하는데, 평소 요청에도 영향을 주므로 따로 정한다.

## 12. 지표 대시보드 (Grafana Cloud)

서버(CPU·메모리·디스크)와 앱(요청 수·응답 시간·5xx, JVM 메모리, DB 연결 풀)의 지표를 그래프로 본다. 서버에서는 수집 프로그램(Grafana Alloy, `findtheatre-alloy`) 하나만 돌고, 저장과 그래프는 Grafana Cloud 무료 요금제가 맡는다(사용자 3명, 지표 1만 시계열, 보관 14일).

- 수집 설정: `deploy/alloy/config.alloy`. 60초마다 모으고, 대시보드에 쓰는 지표만 남겨 보낸다(격리 환경에서 약 110 시계열).
- 앱 지표 경로 `/actuator/prometheus`는 수집 프로그램이 같은 네트워크에서 앱에 직접 읽는다. 외부에는 404다.
- 메모리 상한 256MB. 개발 서버에서 평상시 약 47MB. 격리 환경에서 전송이 2분 끊긴 동안 43MB였고, 끊긴 구간의 지표도 복구 뒤 모두 도착했다.
- 서버 밖으로 보내는 양은 하루 약 9MB(개발 서버 측정)라 GCP 외부 전송 요금은 한 달 몇 센트 수준이다.
- 접속 정보(`GRAFANA_CLOUD_PROM_URL`·`_USER`·`_TOKEN`)는 환경 파일에 둔다. 토큰은 Grafana Cloud의 Cloud access policies에서 `metrics:write`만 준 정책으로 만들고, 기한은 180일로 한다(만료되면 지표가 조용히 끊기므로 만료일을 팀에 공유한다). 값이 없으면 Compose가 실행을 멈춘다.

**접속 정보 넣기**: 토큰은 명령줄에 쓰지 않고 입력으로 넣는다. 명령을 실행해 `Grafana 토큰:`이 뜬 **다음에** 토큰을 복사해 붙여 넣는다(먼저 복사해 두면 클립보드에 남은 명령이 들어갈 수 있다). 바꿀 때는 먼저 기존 `GRAFANA_CLOUD_PROM_` 세 줄을 지운다("8.").

```bash
read -rs -p 'Grafana 토큰: ' T; echo; if [[ $T == glc_* && $T != *[[:space:]]* ]]; then printf 'GRAFANA_CLOUD_PROM_URL=<Remote Write 주소>\nGRAFANA_CLOUD_PROM_USER=<사용자 번호>\nGRAFANA_CLOUD_PROM_TOKEN=%s\n' "$T" | sudo tee -a /etc/findtheatre/app.env >/dev/null && echo "저장 완료 (길이 ${#T})"; else echo "glc_로 시작하는 토큰이 아님 - 저장하지 않음 (길이 ${#T})"; fi; unset T
```

Remote Write 주소와 사용자 번호는 Grafana Cloud의 Connections → Hosted Prometheus metrics 화면에 나온다(비밀값 아님).

**처음 켜기·설정 바꾸기**: `deploy.sh`는 앱만 바꾸므로 수집 프로그램은 따로 반영한다.

```bash
sudo deploy/compose.sh up -d alloy
sudo deploy/compose.sh logs --tail 20 alloy        # 오류가 계속 나오지 않아야 한다
sudo docker stats --no-stream findtheatre-alloy     # 메모리
```

Grafana Cloud의 Explore에서 `up`을 실행해 `findtheatre-app`(앱)과 `integrations/unix`(서버) 두 줄이 1이면 지표가 들어오는 것이다.

**대시보드**: `deploy/grafana/showmoa-dev-dashboard.json`을 Grafana의 Dashboards → New → Import → Upload dashboard JSON file로 가져온다. 패널 제목 옆 `i`에 패널마다 읽는 법이 있다.

| 줄 | 패널 |
| --- | --- |
| 지금 상태 | 앱 상태, 분당 요청 수, 서버 오류(5xx) 비율, 서버 CPU·메모리·디스크 |
| 요청 | 응답 코드별 분당 요청 수, 응답 시간(평균, 경로별 p95 상위 5개) |
| 서버 | CPU(서버 전체, 앱), 메모리(사용, 전체, 스왑), 부하 |
| 앱 내부 | JVM 힙 메모리, DB 연결 풀(사용 중, 쉬는 중, 대기, 최대) |

요청 패널은 상태 확인·지표 요청(`/actuator`)을 뺀다. 대시보드를 고치면 Grafana에서 JSON을 내보내 이 파일을 바꾸고 PR로 남긴다.

## 13. 신호 감시 (Healthchecks.io)

백업과 매일 동기화가 **실패했거나 아예 돌지 않았을 때** 알림을 받는다. 작업이 끝나면 신호를 보내고, 정해진 시간 안에 신호가 오지 않거나 실패 신호가 오면 Healthchecks.io가 알린다.

| 신호 | 보내는 것 | 시각 | 주소(환경 파일) |
| --- | --- | --- | --- |
| 백업 | `backup.sh`가 성공하면 성공, 실패하면 실패(종료 코드) | 매일 03:30 | `HEALTHCHECK_BACKUP_URL` |
| 동기화 | `sync-check.sh`가 그날 06:00 이후 앱 로그의 동기화 종료 줄을 보고 `SUCCESS`면 성공, 일부 실패·중단·예외·종료 줄 없음이면 실패(이유 포함) | 매일 08:30 | `HEALTHCHECK_SYNC_URL` |

- Healthchecks.io 설정: 백업은 주기 1일·유예 1시간, 동기화는 주기 1일·유예 2시간.
- 동기화 확인은 앱 로그를 보므로, 동기화 뒤 08:30 전에 배포하면 로그가 사라져 실패 알림이 온다(놓치는 쪽이 아니라 더 알리는 쪽). 이때는 배포 전에 뽑아 둔 결과로 판단한다.
- 신호 주소가 비어 있으면 신호를 보내지 않고 작업은 그대로 돈다. 신호를 보내지 못해도 작업 결과는 바뀌지 않는다.
- 신호 주소는 비밀값(주소를 아는 사람은 신호를 보낼 수 있다)이라 명령줄에 쓰지 않고 입력으로 넣는다. `신호 주소:`가 뜬 다음에 붙여 넣는다. 동기화는 `HEALTHCHECK_BACKUP_URL`을 `HEALTHCHECK_SYNC_URL`로 바꿔 실행한다.

  ```bash
  read -rs -p '신호 주소: ' U; echo; if [[ $U == https://hc-ping.com/* && $U != *[[:space:]]* ]]; then printf 'HEALTHCHECK_BACKUP_URL=%s\n' "$U" | sudo tee -a /etc/findtheatre/app.env >/dev/null && echo "저장 완료 (길이 ${#U})"; else echo "hc-ping.com 주소가 아님 - 저장하지 않음 (길이 ${#U})"; fi; unset U
  ```

- 새 check는 첫 신호를 받기 전에는 알리지 않는다. 주소를 넣은 뒤 `sudo deploy/backup.sh`를 한 번 돌려 시작시킨다(마지막 줄 `신호 보냄: ok`).
- 예약 작업을 바꾼 커밋을 받으면 cron 파일을 다시 설치한다(자동 배포 줄도 이 파일에 있다): `sudo install -m 644 deploy/findtheatre.cron /etc/cron.d/findtheatre`
- 배포 신호(선택): 같은 방식으로 새 check를 만들고 `HEALTHCHECK_DEPLOY_URL`로 넣는다. 자동 배포가 성공하면 성공 신호를, 실패하면 실패 신호를 보낸다. 없으면 신호 없이 로그만 남는다.
- 수동 확인: `sudo deploy/sync-check.sh`, 기록은 `/var/log/findtheatre/sync-check.log`

## 14. 외부 접속 감시 (UptimeRobot)

서버 밖에서 5분마다 상태 확인을 불러, 응답이 없거나 정상이 아니면 메일로 알린다. 서버 안에서 서버를 감시하면 서버가 통째로 멈췄을 때 알림도 함께 멈추므로 밖에서 본다.

| 설정 | 값 |
| --- | --- |
| 종류·주기 | HTTP(s), 5분(무료) |
| 주소 | `https://<도메인>/actuator/health` |
| 인증 | Advanced settings → Auth. type `HTTP Basic`, 사용자 `monitor`, 비밀번호는 팀 비밀번호 관리 도구("11.") |
| 판정 | 2xx·3xx면 정상. 401·5xx·30초 안에 응답 없음이면 장애. 요청은 HEAD로 보내고 실패하면 GET으로 다시 해 본다 |
| 알림 | 가입 메일. 팀 공유 메일은 Integrations에서 추가한다 |

- 잡는 것과 못 잡는 것, 알림을 받았을 때 볼 것: `monitoring.md` 2·6장.
- 감시 계정 비밀번호를 바꾸면("11.") UptimeRobot의 비밀번호도 같이 바꾼다. 안 바꾸면 401로 장애 알림이 온다.
- 알림 시험: 감시 화면의 Test Notification. 실제 장애·복구 알림은 비밀번호를 일부러 틀리게 저장했다가 되돌려 확인한다(5분 주기라 10분쯤 걸린다).

## 15. 성능 기준선 (k6)

조회 API의 응답 시간과 오류율을 정해진 부하에서 재서 기준선으로 남긴다. 구성, 결과 읽는 법, 수치 기준, 함께 보는 순서는 `monitoring.md` 5장에 있다. 결과는 04 문서에 기록한다(Grafana는 14일만 보관).

- 서버 밖(Docker가 있는 PC)에서 실행한다. 서버 안에서 돌리면 k6가 앱과 자원을 나눠 써 결과가 흐려진다.
- 실행 전에 팀에 알리고, 동기화(06:00 무렵)·백업(03:30) 시간대를 피한다.

```bash
docker run --rm -i -e BASE_URL=https://showmoa-dev.duckdns.org grafana/k6:1.3.0 run -q - < perf/k6/baseline.js
```
