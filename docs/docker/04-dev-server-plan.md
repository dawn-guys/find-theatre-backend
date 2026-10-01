# 04. 개발 서버 배포

## 목표

GCP VM 한 대에 개발 서버를 올린다. 앱·PostGIS·Valkey·Caddy를 모두 컨테이너로 띄워 Compose 하나로 관리하고, `https://showmoa-dev.duckdns.org`로 접속한다. 여기서 만든 절차를 `server-deploy-guide.md`로 정리하고, 운영 서버(05)에서 다시 쓴다.

**전제:** 01(설정 구조), 02(Compose 기본 파일), 03(스키마 스크립트, #45) 완료.

**변경 파일:** `Dockerfile`, `.dockerignore`, `docker-compose.server.yml`, `deploy/Caddyfile`, `deploy/` 아래 서버 스크립트, `docs/docker/server-deploy-guide.md`(모두 신규), `docs/docker/README.md`, `docs/docker/configuration.md`, `docs/sql/README.md`(적용 기록), `docs/kopis-daily-sync-plan.md`(배포 후 확인 기록).

## 확정된 결정 (2026-09-27)

처음 계획(Oracle ARM 서버, jar와 systemd, 도메인 없음)에서 바뀐 결정이다.

| 항목 | 결정 | 이유 |
| --- | --- | --- |
| 서버 | GCP e2-medium(x86, 메모리 4GB, 스왑 2GB), Ubuntu 24.04, 시간대 KST. Docker만 설치한다 | x86이라 로컬과 같은 `postgis/postgis:18-3.6` 이미지를 그대로 쓴다. ARM 대응(`imresamu/postgis`)은 필요 없다 |
| 앱 실행 | **컨테이너.** 처음 결정(jar + systemd)을 바꾼다 | 서버에 Java를 따로 설치하지 않고, 앱·DB·캐시·프록시를 Compose 하나로 시작·중지·재시작한다. 재부팅 후 자동 시작도 `restart` 정책으로 처리한다 |
| 이미지 빌드 | 서버에서 저장소를 받아 빌드한다(`docker compose build`). 레지스트리는 쓰지 않는다 | 가장 단순하다. Apple Silicon Mac에서 빌드하면 arm64 이미지가 나와 서버와 맞지 않는 문제도 피한다. 빌드가 서버 메모리에 부담이 되면 CI에서 빌드해 레지스트리(GHCR)에서 받는 방식으로 바꾼다 |
| 환경 범위 | **dev만 먼저 올린다.** prod를 같은 VM에 둘지는 5단계에서 실제 메모리 사용량을 보고 정한다 | 4GB에 앱·DB·캐시 두 벌은 여유가 적고, dev 문제가 prod에 영향을 줄 수 있다 |
| 도메인·HTTPS | DuckDNS `showmoa-dev.duckdns.org`(prod는 `showmoa.duckdns.org`) + **Caddy**가 Let's Encrypt 인증서를 자동으로 발급·갱신한다 | HTTPS가 있어야 구글 로그인을 개발 서버에서 테스트할 수 있다. Caddy는 설정 몇 줄로 인증서까지 처리한다 |
| 공개 포트 | 외부에는 22(SSH)·80·443만 연다. 앱(8080)은 호스트에 공개하지 않고 Caddy만 컨테이너 네트워크로 접근한다. DB·캐시는 02대로 `127.0.0.1`에만 바인딩한다 | Docker가 공개한 포트는 호스트 방화벽(ufw)을 우회하므로, 공개하지 않는 것이 실제 차단 수단이다 |
| 설정 주입 | 비밀값은 서버 환경 파일 `/etc/findtheatre/app.env` 하나에 둔다(root 소유, 권한 `600`). 프로필(`dev`), 컨테이너 주소(`DB_HOST=postgres` 등), 시간대처럼 서버 구성에 따라 정해지는 값은 `docker-compose.server.yml`에 커밋한다 | Compose와 앱이 같은 파일을 읽어 비밀번호가 어긋나지 않는다. 프로필을 파일에 고정해 누락을 막는다 |
| 시간대 | 앱 컨테이너에 `TZ=Asia/Seoul` | 컨테이너는 호스트가 KST여도 기본이 UTC다. `createdAt`·`updatedAt`이 JVM 기본 시간대를 따르므로 로컬과 맞춘다 |
| 첫 데이터 | 이미 채워진 로컬 Docker DB에서 공연·극장 4개 테이블의 데이터만 복사한다(`docs/kopis-daily-sync-plan.md` 후속 과제 7) | 빈 DB는 매일 동기화로 다 채우는 데 이틀쯤 걸린다 |
| 백업 | 팀 결정 전까지 매일 `pg_dump`로 서버 안에 7일분을 보관한다 | 계정·찜 데이터는 KOPIS 동기화로 복구되지 않는다 |

## 미정

| 항목 | 필요한 곳 | 결정할 사람 |
| --- | --- | --- |
| ~~개발 서버용 프론트 주소~~ → 정해짐(2026-09-30): `https://showmoa.vercel.app`. 5단계 진행 기록 참고 | 3단계 환경 파일(정해지지 않았으면 임시값), 5단계 로그인 확인 | 프론트 담당 |
| 개발 서버 백업을 생략해도 되는지 | 6단계 | 팀 |
| 백업을 서버 밖에도 보관할지와 방법(예: GCS 버킷, 30일 뒤 자동 삭제). 지금 백업은 같은 VM에만 있어 VM 디스크를 잃으면 원본과 함께 잃는다. 가입·찜 데이터가 생겼다 | 6단계 | 팀 |
| 서버 SSH 접근 인원과 배포 담당 | 6단계 가이드 | 팀 |
| 알림 받을 곳(Slack·메일)과 외부 감시 서비스 | 7단계 | 팀 |

## 진행 방식

- 단계마다 확인 체크리스트를 채우고 다음 단계로 넘어간다.
- 1·2단계는 로컬에서 확인한다. 3단계부터는 서버 작업자가 명령을 실행하고, 결과를 이 문서의 "진행 상황"에 기록한다.
- VM 생성, 방화벽, 고정 IP, DuckDNS 레코드처럼 GCP 콘솔에서 하는 준비는 3단계 전제로 둔다.

## 1단계. 앱 이미지

**목표:** 저장소만으로 앱 이미지를 빌드하고, 그 이미지가 `dev` 프로필로 로컬 DB에 붙어 정상 시작한다.

**변경 파일:** `Dockerfile`, `.dockerignore`

**할 일**

1. 다단계 `Dockerfile`을 만든다.
   - 빌드 단계: `eclipse-temurin:21-jdk`에서 `./gradlew bootJar`. 테스트는 DB가 필요하므로 이미지 빌드에서는 돌리지 않는다(`bootJar`는 `test`에 의존하지 않는다). Gradle 캐시를 BuildKit 캐시 마운트로 유지해 소스만 바뀌면 의존성을 다시 받지 않게 한다.
   - 실행 단계: `eclipse-temurin:21-jre`. jar만 복사하고 root가 아닌 계정으로 실행한다.
   - 메모리: 컨테이너 한도에 맞춰 힙을 잡도록 `-XX:MaxRAMPercentage`를 쓴다(값은 2단계의 `mem_limit`과 함께 정한다).
2. `.dockerignore`로 빌드 컨텍스트에서 `.env`, `.local/`, `build/`, `.gradle/`, `.git/`, IDE 파일, `src/main/resources/application-local.yml`을 뺀다. 비밀값과 개인 파일이 이미지에 들어가지 않게 한다.
   - `application-local.yml`은 Git에서만 제외돼 있어 로컬 체크아웃에는 있다. 빌드 컨텍스트에 들어가면 jar 안(`BOOT-INF/classes`)에 포함된다. `dev` 프로필에서 읽히지 않아도 파일 자체가 배포된다.

**확인 체크리스트**

- [x] x86 Docker에서 이미지가 빌드된다. 소스만 바꿔 다시 빌드하면 의존성을 다시 받지 않는다(네트워크를 끊은 재빌드가 성공).
- [x] 이미지 안에 `.env`, `.local/`, `.git/`이 없다(`docker run --rm --entrypoint ls ...`로 확인).
- [x] `application-local.yml`이 있는 로컬 체크아웃에서 빌드해도 jar 안에 개인 설정 파일이 없다(JRE 이미지에는 `jar` 도구가 없으므로 `docker cp`로 jar를 꺼내 `jar tf`로 확인).
- [x] 컨테이너 프로세스가 root가 아니다.
- [x] 로컬 DB·Valkey에 붙여 `dev` 프로필로 띄우면 시작 로그에 `The following 1 profile is active: "dev"`와 `KOPIS 키 확인 완료`가 나오고, `ddl-auto: validate`로 오류 없이 시작한다.
- [x] 이미지 크기와 시작 직후 메모리 사용량을 기록했다.

**결과 (2026-09-27, 로컬 x86 Docker 29.6)**

- 빌드: 캐시 없는 첫 빌드 약 110초(베이스 이미지 받기 포함). 소스만 바꾼 재빌드 23초이고, 네트워크를 끊어도(`--network=none`) 성공했다.
- 이미지 605MB 중 jar는 약 80MB다. 빌드 컨텍스트는 287KB다. jar 안의 설정 파일은 `application.yml`, `-dev`, `-prod` 세 개이고 devtools는 들어가지 않았다.
- 실행 계정: `uid=10001(app)`.
- `dev` 프로필 기동: 시작 9.6초, `KOPIS 키 확인 완료`, 오류 0건, `/v3/api-docs` 200, 컨테이너 시간 KST.
- 메모리: 한도 1GB에서 시작 직후 약 375MiB. 이때 최대 힙은 768MB(한도의 75%)다. 힙이 가득 차면 힙 밖 메모리(메타스페이스·스레드 등)까지 더해 한도를 넘을 수 있으므로, 2단계에서 `mem_limit`과 비율을 함께 정한다.

**계획과 달라진 점**

- **의존성 층 대신 캐시 마운트를 쓴다.** 처음에는 `gradle dependencies`를 별도 층으로 두었으나, 이 작업은 의존성 목록(메타데이터)만 받고 jar는 받지 않는다. 층은 `CACHED`로 표시돼도 소스를 바꾸면 `bootJar` 단계에서 jar를 모두 다시 받았다. 이 사실은 재빌드 중 Maven Central 연결이 끊겨 실패하면서 드러났다. 그래서 `RUN --mount=type=cache,target=/root/.gradle`로 Gradle 캐시를 유지하는 방식으로 바꿨다. 이 방식은 BuildKit이 필요하며, Docker 23 이상은 기본으로 켜져 있다.
- 제외 규칙을 확인했다. `.dockerignore`에서 `application-local.yml` 줄만 빼고 빌드하면 jar에 이 파일이 들어갔다. 확인한 뒤 규칙을 되돌렸다.
- `.dockerignore`는 목록에 적은 것만 넣는 방식으로 썼다. 그래서 저장소 밖 개인 파일이나 앞으로 생길 파일이 빌드 컨텍스트에 섞이지 않는다.

## 2단계. 서버 Compose와 Caddy

**목표:** 서버에서 쓸 Compose 구성(기본 파일 + 서버 override)과 Caddy 설정을 저장소에 만들고, 병합 결과와 프록시 동작을 로컬에서 확인한다.

**변경 파일:** `docker-compose.server.yml`, `deploy/Caddyfile`, `deploy/compose.sh`(서버 Compose 명령 래퍼), `docs/docker/configuration.md`, `application.yml`·`application-prod.yml`(주석만)

**할 일**

1. `docker-compose.server.yml`에 서버에만 필요한 것을 둔다.
   - `app` 서비스: 1단계 이미지 빌드, `env_file: /etc/findtheatre/app.env`, `environment`로 `SPRING_PROFILES_ACTIVE=dev`·`DB_HOST=postgres`·`DB_PORT=5432`·`REDIS_HOST=redis`·`REDIS_PORT=6379`·`TZ=Asia/Seoul`·`TRUSTED_PROXY_CIDR`. `ports`는 두지 않는다. `postgres`·`redis`가 healthy가 된 뒤 시작한다. `mem_limit`을 둔다.
   - `caddy` 서비스: `caddy` 공식 이미지, 80·443 공개, 인증서 볼륨(`caddy_data`)을 유지한다. 볼륨을 지우면 인증서를 다시 발급받아야 하고, Let's Encrypt 발급 횟수 제한에 걸릴 수 있다.
   - 모든 서비스에 `restart: unless-stopped`.
   - `postgres`·`redis`의 `ports`는 다시 정의하지 않는다. override에 `ports`를 쓰면 기본 파일의 목록과 합쳐져 의도하지 않은 바인딩이 생긴다.
2. **프록시 신뢰 설정.** `application.yml`의 `server.tomcat.remoteip.internal-proxies`는 `TRUSTED_PROXY_CIDR`를 받는다.
   - 변수를 지정하지 않으면 기본값 `^$`(어떤 주소와도 맞지 않는 정규식)가 적용돼, 앱이 `X-Forwarded-Proto`를 무시하고 자기 주소를 `http://`로 안다. 그러면 OAuth redirect URI가 `http://...`로 만들어져 구글 로그인이 실패한다.
   - Compose 기본 네트워크의 대역을 고정하고 Caddy에 고정 IP를 준 뒤, 그 IP 하나만 신뢰한다(대역 전체를 신뢰하면 같은 네트워크의 다른 컨테이너가 헤더를 조작할 수 있다).
   - 값은 CIDR로 쓴다(예: `172.30.0.10/32`). 이 프로젝트의 Tomcat(11.0.24)은 값에 `/`가 있으면 CIDR로, 없으면 정규식으로 해석한다. CIDR에는 `$`·`\`가 없어 Compose 변수 치환과 이스케이프 문제가 없다. `application.yml`의 주석도 이에 맞게 고친다.
   - **빈 문자열은 쓰지 않는다.** "지정하지 않음"(기본값 `^$` 적용)과 "빈 문자열 지정"은 다르다. Tomcat 11.0.24 코드에서는 빈 문자열이 "신뢰하는 프록시 없음"으로 처리되지만, Spring Boot 문서는 빈 값을 "모든 프록시 신뢰"로 설명한다. 버전에 따라 달라질 수 있으므로, override에는 값을 직접 적고 비어 있을 수 있는 변수(`${VAR:-}`)로 받지 않는다.
3. `deploy/Caddyfile`: 도메인을 받아 `app:8080`으로 넘긴다. 도메인은 환경 파일의 `APP_DOMAIN`으로 받는다.
4. `deploy/compose.sh`: 서버 Compose 명령(`docker compose --env-file /etc/findtheatre/app.env -f docker-compose.yml -f docker-compose.server.yml ...`)을 감싼다. `--env-file`을 빠뜨리면 필수 `DB_*` 값이 없어 실패하므로 매번 손으로 치지 않게 한다.
5. `configuration.md`에 서버에서 쓰는 변수(`APP_DOMAIN`)와 override가 정하는 값을 추가하고, systemd 기준 설명(값 주입 경로, 프로필 지정)을 컨테이너 기준으로 고친다. `application.yml`·`application-prod.yml`의 주석도 같이 고친다.

**확인 체크리스트**

- [x] 병합 결과(`config`)에서 `postgres`·`redis`의 `ports`는 `host_ip: 127.0.0.1`뿐이고, `app`에는 `ports`가 없으며, 호스트에 공개되는 포트는 `caddy`의 80·443뿐이다.
- [x] `app`의 `SPRING_PROFILES_ACTIVE`가 `dev`이고, 비밀값은 커밋된 파일에 없다.
- [x] 로컬에서 전체를 띄우고 Caddy(로컬은 자체 인증서)를 거쳐 `/v3/api-docs`가 응답한다.
- [x] Caddy를 거친 `/oauth2/authorization/google` 응답의 `redirect_uri`가 `https://`로 시작한다.
- [x] 신뢰 패턴을 명시적으로 `^$`로 바꾸면 `redirect_uri`가 `http://`가 된다. Compose 파일에는 `'^$$'`로 적는다. `config` 출력은 `$`를 다시 이스케이프해 `^$$`로 보여 주므로, 실제 값은 컨테이너 안(`docker exec ... sh -c 'echo $TRUSTED_PROXY_CIDR'`)에서 `^$`인지 확인한다.
- [x] 앱이 인식한 클라이언트 IP가 Caddy IP가 아니라 실제 접속 IP다. 로그인 실패 기록 키 `login-attempt:ip:<이메일>:<IP>`로 확인한다.

**결과 (2026-09-27, 로컬 x86 Docker)**

로컬 검증은 서버와 같은 두 Compose 파일에 개인 검증용 override를 하나 더 얹어, 별도 프로젝트(`-p ft-stage2`)로 실행했다. 이 override는 저장소에 넣지 않았다. 기존 로컬 컨테이너와 겹치지 않게 컨테이너 이름과 Caddy 포트만 바꾸고, Docker가 원격이라 바인드 마운트가 안 되므로 Caddyfile을 내용으로 넣었다. 빈 DB에는 3단계와 같은 명령으로 `000_schema.sql`을 적용했다.

- 병합 결과: `caddy` `0.0.0.0:80`·`0.0.0.0:443`, `postgres`·`redis` `127.0.0.1`만, `app` 포트 없음, `mem_limit` 1g, 모든 서비스 `restart: unless-stopped`.
- Caddy 경유(외부 사용자 역할의 컨테이너 `172.30.0.50`에서 요청):
  - `https://.../v3/api-docs` 200
  - `http://`는 308로 `https://`에 넘어간다
  - OAuth `redirect_uri=https://localhost/login/oauth2/code/google`
- 클라이언트 IP: `X-Forwarded-For: 1.2.3.4`를 위조해 보내도 앱은 실제 접속 IP `172.30.0.50`을 기록했다. Caddy는 들어오는 `X-Forwarded-For`를 믿지 않고 새로 쓴다.
- 부정 테스트(`^$`): `redirect_uri=http://...`, 기록된 IP는 Caddy의 `172.30.0.10`. 되돌린 뒤 정상으로 돌아왔다.
- 메모리(시작 직후): 앱 386MiB / 1GiB, PostGIS 83MiB, Valkey 5MiB, Caddy 14MiB. 합계 약 490MiB.

**1단계와 달라진 점·알게 된 것**

- **힙 비율을 75%에서 60%로 낮췄다**(`Dockerfile`). `mem_limit`을 1g로 정하면 최대 힙은 616MB가 되고, 힙 밖 메모리를 위해 약 400MB가 남는다. 동기화 중 사용량은 5단계에서 재고 조정한다.
- **Compose 변수 치환은 셸 환경변수를 `--env-file`보다 우선한다.** 셸에 `DB_PASSWORD`가 있는 상태로 새 DB 볼륨을 만들었더니, DB는 셸 값으로 초기화되고 앱은 환경 파일 값을 받아 인증에 실패했다. 서버에서는 `sudo deploy/compose.sh`로 실행해 피한다(`sudo`는 환경변수를 초기화한다). `configuration.md` 트러블슈팅에 적었다.
- `deploy/compose.sh`는 프로젝트 이름을 `findtheatre`로 고정한다. 고정하지 않으면 clone한 폴더 이름(예: `repo`)이 볼륨·네트워크 이름이 된다.
- `.gitattributes`에 `*.sh text eol=lf`를 추가했다. Windows에서 체크아웃해도 스크립트 줄바꿈이 깨지지 않게 하기 위해서다.
- Caddy 이미지는 `caddy:2.11.4`로 고정했다.

**2단계 검토 반영 (2026-09-27)**

- **로그 용량 제한:** 네 서비스 모두 `json-file` 로그를 10MB × 3개까지만 보관한다(`x-logging` 공통 설정). 제한이 없으면 컨테이너 로그가 디스크를 계속 채운다.
- **환경변수 충돌 검사:** `deploy/compose.sh`는 셸에 Compose가 치환하는 변수(`DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`, `DB_PORT`, `REDIS_PASSWORD`, `REDIS_PORT`, `APP_DOMAIN`)가 있으면 실행하지 않고 멈춘다. 셸에 `DB_PASSWORD`가 있을 때 종료 코드 1, 없을 때 정상 진행하는 것을 확인했다(macOS bash 3.2).
- 모니터링은 7단계로 따로 두고 04의 완료 조건으로 삼는다.

## 3단계. 서버 준비와 DB·캐시 기동

**전제(GCP 콘솔):** VM 생성, 고정 외부 IP 예약, DuckDNS `showmoa-dev`가 그 IP를 가리킴, 방화벽은 22·80·443만 허용, Docker(Compose 플러그인 포함) 설치. 고정 IP가 없으면 VM을 멈췄다 켤 때 IP가 바뀌어 도메인이 끊긴다.

**목표:** 서버에 저장소와 환경 파일을 두고 DB·캐시를 띄워 `000_schema.sql`을 적용한다.

**서버의 Compose 명령은 기동·복사·적용·조회 모두 `sudo deploy/compose.sh ...`로 실행한다.** 일반 `docker compose`는 서버 환경 파일과 서버 override를 읽지 않는다. `sudo`를 빼면 셸 환경변수 충돌 검사에 걸리거나, 셸 값으로 DB가 초기화될 수 있다(2단계). 명령은 저장소 경로(`/opt/findtheatre/repo`)에서 실행한다.

**할 일**

1. 저장소가 private이므로 서버에서 **읽기 전용 배포 키**(GitHub Deploy key)를 만들어 저장소에 등록하고, `/opt/findtheatre/repo`에 clone한다. 이 경로에는 `.env`를 만들지 않는다.
   - 조직(dawn-guys) 정책에서 배포 키가 꺼져 있으면 등록이 `Deploy keys are disabled for this repository`로 실패한다. 조직 admin이 조직 설정에서 배포 키를 허용한다.
   - 키 경로는 `~` 대신 `"$HOME"`으로 쓴다. 명령을 복사하다 `\~`처럼 이스케이프가 붙으면 경로가 깨진다.
2. `/etc/findtheatre/app.env`를 만든다(root 소유, 권한 `600`). `configuration.md`의 변수를 모두 넣는다. 작성 규칙(따옴표·`$`·공백 금지)을 지킨다.
   - DB·Valkey 비밀번호와 JWT 비밀키는 서버에서 `openssl rand`로 만들어 바로 파일에 쓴다. 채팅·문서·터미널 출력에 남기지 않는다. DB 비밀번호는 잊어도 DB 안에서 `ALTER USER`로 바꿀 수 있고(6단계 교체 절차), JWT 비밀키를 바꾸면 로그인만 다시 하면 된다.
   - 외부 서비스 값(구글·카카오, KOPIS, 메일, 네이버)은 `sudo nano`로 서버에서 직접 채운다. 이 값들은 5단계 앱 기동 전까지만 채우면 된다(3·4단계는 DB·Valkey 값과 `APP_DOMAIN`만 쓴다).
   - 확인은 값 대신 키 이름과 길이만 출력해서 한다.
   - `MAIL_PASSWORD`는 팀 공용 발송 계정에서 **dev 서버용 앱 비밀번호를 새로 발급**해 넣는다. 로컬용과 같은 값을 쓰면, 누군가의 로컬 값이 유출돼 폐기할 때 서버 메일 발송도 함께 멈춘다.
   - `APP_CORS_ALLOWED_ORIGINS`·`APP_OAUTH2_REDIRECT_URI`는 `dev` 프로필에서 기본값이 없는 필수값이라, 비어 있으면 5단계에서 앱이 시작하지 않는다. 프론트 주소가 정해졌으면 그 값을 넣고, 아니면 프론트 로컬 개발 주소(`http://localhost:3000`, `http://localhost:3000/oauth/callback`)를 임시값으로 넣는다. 임시값임을 진행 상황에 기록하고, 5단계에서 실제 주소로 바꾼다.
3. `sudo deploy/compose.sh up -d --wait postgres redis`로 DB·캐시만 먼저 띄운다.
4. `000_schema.sql`을 `docs/sql/README.md`의 적용 방식(`ON_ERROR_STOP`, `--single-transaction`)으로 적용하고, README의 적용 기록 표에 남긴다. 서버에서는 이렇게 실행한다.

   ```bash
   sudo deploy/compose.sh cp docs/sql/000_schema.sql postgres:/tmp/000_schema.sql
   sudo deploy/compose.sh exec -T postgres sh -c 'psql -v ON_ERROR_STOP=1 --single-transaction -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f /tmp/000_schema.sql'
   ```

**확인 체크리스트**

- [x] `postgres`·`redis` 컨테이너가 healthy다.
- [x] 스키마 적용 종료 코드가 0이고, `docs/sql/README.md`의 확인 쿼리 결과(PostGIS 확장, URL 컬럼 `text`, 찜 외래키 `ON DELETE CASCADE`)가 맞다.
- [x] `/etc/findtheatre/app.env` 권한이 `600`이고, `/opt/findtheatre/repo`에 `.env`가 없다.
- [x] Valkey가 인증 없는 명령을 거부한다.
- [x] 서버 밖에서 `<서버IP>:5432`, `<서버IP>:6379` 접속이 실패한다.

**진행 기록 (2026-09-27)**

- 서버: GCP `show-moa-prod`(이름과 달리 지금은 dev용), 고정 IP `34.22.88.208`. x86_64, Ubuntu 24.04.5, Docker 29.8.1(부팅 시 자동 시작), Compose v5.5.1, git 2.43. 메모리 3.8GiB(여유 3.2GiB)와 스왑 2GiB, 디스크 29GB 중 23GB 여유, 시간대 Asia/Seoul. 80·443·5432·6379·8080을 쓰는 프로그램 없음.
- 서버 밖에서 확인: `showmoa-dev`·`showmoa` 모두 `34.22.88.208`. 22는 열림, 80·443은 열려 있으나 아직 받는 프로그램이 없음(`Connection refused`), 5432·6379·8080은 방화벽에서 막힘(`timed out`).
- 배포 키: 조직 정책(`deploy_keys_enabled_for_repositories`)이 꺼져 있어 등록이 실패했다. 조직 admin 승인으로 이 값만 켜고, 서버 키를 **읽기 전용**으로 등록했다(`findtheatre-dev-server`).
- 저장소: `/opt/findtheatre/repo`에 clone했다. 배포 브랜치 `chore/dev-server-deploy`, 커밋 `4332595`. 앞으로 갱신은 `git pull --ff-only`로 한다.
- 환경 파일: 서버에서 비밀값을 생성해 만들었다. `-rw------- root root`, 저장소 경로에 `.env` 없음. 외부 서비스 키는 5단계 전에 채운다.
- DB·캐시 기동: 두 컨테이너 healthy. `127.0.0.1:5432`·`127.0.0.1:6379`에만 열림. Valkey는 비밀번호 없는 요청에 `NOAUTH`.
- **첫 스키마 적용이 실패했다**(`duplicate key value ... (extname)=(postgis)`, 종료 코드 3, 전체 롤백). 원인은 healthcheck였다. 새 볼륨을 초기화할 때 이미지는 소켓만 받는 임시 서버를 띄워 PostGIS 확장을 설치하는데, 소켓으로 확인하는 `pg_isready`가 이 임시 서버에도 healthy로 판정했다. 그래서 초기화가 끝나기 전에 스키마를 적용해 확장 생성이 겹쳤다. 로컬에서 새 볼륨으로 재 보니, 소켓 방식은 초기화 완료보다 약 8초 먼저 healthy가 됐고, TCP 방식(`pg_isready -h 127.0.0.1`)은 초기화 완료 뒤에 healthy가 됐다. 기본 `docker-compose.yml`의 healthcheck를 TCP로 바꾸고, 서버와 같은 순서(`up --wait` 직후 적용)로 로컬에서 적용이 성공하는 것을 확인했다. 이 문제는 첫 기동 때 앱에도 같은 방식으로 생길 수 있었다(앱은 DB가 healthy가 된 뒤 시작한다).
- 재적용: 서버를 `774557a`로 갱신해 postgres 컨테이너를 새 healthcheck(`pg_isready -h 127.0.0.1`)로 다시 만든 뒤 적용했다. 종료 코드 0, PostGIS 3.6.4, 테이블 7개, URL 컬럼 `text`, 찜 외래키 두 개 `ON DELETE CASCADE`. `docs/sql/README.md` 적용 기록에 남겼다.
- 서버 밖에서 다시 확인: 5432·6379 모두 `timed out`.

## 4단계. 첫 데이터 복사

**목표:** 로컬 Docker DB의 공연·극장 데이터를 서버 DB로 옮겨, 첫 새벽 동기화가 "둘째 날" 기준으로 돌게 한다(후속 과제 7).

**할 일**

1. 복사 전에 로컬 DB와 서버 DB의 대상 4개 테이블(`theatres`, `performances`, `performance_intro_images`, `performance_ticketing_sites`) 컬럼 이름·타입·순서를 비교한다. 로컬 DB는 `ddl-auto: update`로 만들어져 서버 스키마와 다를 수 있다.
2. 로컬에서 4개 테이블의 **데이터만** 덤프한다(`pg_dump -Fc --data-only -t ...`). 계정·찜 테이블은 넣지 않는다.
3. 덤프 파일을 서버로 옮겨 복원한다(`sudo deploy/compose.sh cp`·`exec`로 컨테이너 안에서 `pg_restore`). 외래키 순서(극장 → 공연 → 이미지·예매처)가 지켜지는지 본다. 옮긴 뒤 서버와 로컬의 덤프 파일을 지운다.
4. ID 시퀀스(`theatres`, `performances`의 identity)가 복사된 최대 ID 뒤로 맞춰졌는지 확인한다. 맞지 않으면 다음 동기화의 새 공연 저장이 키 중복으로 실패한다.

**확인 체크리스트**

- [x] 4개 테이블의 행 수가 로컬과 같다.
- [x] `theatres`·`performances`의 다음 ID가 현재 최대 ID보다 크다.
- [x] `users`·`wishlists`는 비어 있다.
- [x] 극장 좌표가 들어 있어 지도 거리 정렬 쿼리가 결과를 낸다.

**진행 기록 (2026-09-27)**

- 컬럼 비교: 로컬 DB와 서버 DB의 4개 테이블 컬럼(이름·타입·길이·NULL 허용) 44줄이 완전히 같았다.
- 덤프: 로컬에서 `pg_dump -Fc --data-only -t <4개 테이블>`로 만들었다(1.0MB, pg_dump 18.6). 목록상 복원 순서는 극장 → 공연 → 소개 이미지·예매처이고, 두 ID 시퀀스 값(`SEQUENCE SET`)이 들어 있다.
- 전송: GCP 브라우저 SSH의 파일 업로드로 서버 홈에 올렸다. 첫 시도는 파일이 올라가지 않았다(숨김 폴더 `.local/`의 파일이라 선택 창에 보이지 않았다). 다운로드 폴더로 옮겨 다시 올렸고, 서버에서 sha256이 로컬과 같은지 확인했다.
- 복원: theatres가 비어 있을 때만 `pg_restore --data-only --exit-on-error --single-transaction`을 실행하게 해 두었다(`sudo deploy/compose.sh cp`·`exec`). 종료 코드 0.
- 결과(로컬과 모두 같음):
  - 행 수: 극장 1,050, 공연 5,167, 소개 이미지 7,264, 예매처 8,846. `users`·`wishlists`는 0.
  - 최대 ID와 시퀀스: 극장 1050·1050, 공연 5169·5169. 다음 ID는 최대값 뒤에서 이어진다.
  - 좌표가 있는 극장 1,050곳. 대학로 기준 거리 정렬 상위 3곳(공간아울 31m, 해피씨어터 53m, 마루아트홀 56m)이 로컬과 같다.
- 서버 컨테이너와 홈, 로컬의 덤프 파일은 모두 지웠다.

## 5단계. 앱·HTTPS 기동과 동작 확인

**목표:** 앱과 Caddy를 띄워 `https://showmoa-dev.duckdns.org`로 서비스하고, 로그인·검색·재부팅을 확인한다.

**할 일**

1. 배포 시각이 새벽 동기화(dev 06:00~)와 겹치지 않게 한다.
2. `deploy/compose.sh up -d --build`로 앱과 Caddy를 띄운다. 첫 빌드는 서버에서 몇 분 걸린다.
3. 구글·카카오 개발자 콘솔에 `https://showmoa-dev.duckdns.org/login/oauth2/code/{google,kakao}`를 redirect URI로 등록한다.
4. 3단계에서 임시값을 넣었다면, 프론트 주소가 정해진 뒤 `APP_CORS_ALLOWED_ORIGINS`·`APP_OAUTH2_REDIRECT_URI`를 실제 주소로 바꾸고 앱을 다시 띄운다.
5. 메모리를 아래 세 상황에서 잰다. 각 상황에서 컨테이너별 사용량(`docker stats --no-stream`)과 호스트의 가용 메모리·스왑 사용량(`free -m`)을 함께 기록한다.
   - 시작 직후, 요청이 없을 때
   - KOPIS 새벽 동기화 중(dev 06:00~). 사람이 그 시각에 지켜보지 않도록, 동기화 시간대에 1분 간격으로 기록하는 명령을 가이드에 둔다.
   - 기존 앱이 실행 중인 상태에서 이미지를 다시 빌드할 때(코드 갱신 배포와 같은 조건)
6. 5번 결과로 prod를 같은 VM에 둘 수 있는지 판단한다. 가장 높았던 순간에도 스왑을 계속 쓰지 않고, prod 한 벌(앱·DB·캐시)이 더 들어갈 여유가 있어야 한다.

**확인 체크리스트**

- [x] 브라우저에서 `https://showmoa-dev.duckdns.org/v3/api-docs`가 유효한 인증서로 응답한다. `http://`는 `https://`로 넘어간다.
- [x] 시작 로그에 활성 프로필 `dev`, `KOPIS 키 확인 완료`가 있고 오류가 없다.
- [x] 지도 기반 극장 검색과 공연 목록 API가 복사한 데이터를 돌려준다.
- [x] 인증코드 발송(`/api/email/send`)이 200이고 메일이 실제로 도착한다. 메일 설정은 시작할 때 검사하지 않아 값이 틀려도 앱이 정상으로 뜨므로, 직접 보내서 확인한다. 공용 발송 계정에 새 IP 로그인 보안 경고가 왔는지도 본다.
- [ ] 환경 파일의 프론트 주소가 실제 값으로 바뀌었고, 카카오·구글 로그인이 모두 끝까지 동작한다.
- [x] 에러 응답에 스택 트레이스가 없다.
- [x] 서버 밖에서 `<서버IP>:8080` 접속이 실패한다.
- [x] VM을 재부팅한 뒤 네 컨테이너가 모두 자동으로 다시 뜨고 HTTPS가 동작한다.
- [x] 세 상황(시작 직후, 동기화 중, 재빌드 중)의 컨테이너별 메모리와 호스트 가용 메모리·스왑 사용량, 그리고 prod를 같은 VM에 둘지에 대한 판단을 기록했다.
- [x] 다음 날 06:00 동기화 결과를 `docs/kopis-daily-sync-plan.md`의 "배포 후 확인"에 기록했다.

**진행 기록 (2026-09-27)**

- 기동: 서버에서 `sudo deploy/compose.sh up -d --build`. 첫 빌드 2분 55초(베이스 이미지 받기 포함). 앱은 `dev` 프로필로 21초 만에 시작했고 `KOPIS 키 확인 완료`, ERROR 없음, 컨테이너 시간 KST.
- HTTPS: Caddy가 Let's Encrypt 인증서를 발급받았다(만료 2026-12-26, 자동 갱신). 서버 밖에서 `http`는 308로 `https`에 넘어가고, `/v3/api-docs`는 200.
- API(서버 밖): 공연 목록 전체 5,167건. 대학로 주변 지도 조회 89곳이고, 가까운 순서가 로컬과 같다. 없는 공연은 404 problem+json으로만 응답하고 스택 트레이스는 없다. OAuth `redirect_uri`는 구글·카카오 모두 `https://showmoa-dev.duckdns.org/login/oauth2/code/...`.
- 클라이언트 IP: 서버 밖(Mac 공인 IP)에서 로그인에 일부러 실패하자 `login-attempt:ip:...:<그 IP>`로 기록됐다.
- 포트: 서버 밖에서 8080·5432·6379는 막혀 있다.
- 메일·회원가입·로그인: 개발 서버 Swagger에서 인증 메일 발송 → 인증 → 가입 → 로그인까지 동작했다(직접 확인).
- 재부팅: `sudo reboot` 뒤 네 컨테이너가 모두 자동으로 다시 떴다. 서버 밖에서 HTTPS 200, DB 조회, Valkey 기록(로그인 실패 401)을 확인했다.
- 메모리: 첫 빌드 중 가용 메모리 최저 2,442MB, 스왑 0. 시작 직후 앱 329MiB / 1GiB, PostGIS 56MiB, Valkey 6MiB, Caddy 42MiB, 호스트 가용 2.8GB. 소스 변경 없이 재빌드하면 모두 캐시라(1.8초) 재빌드 중 메모리는 측정되지 않았다. 6단계 배포 스크립트를 시험할 때 실제 코드 변경으로 다시 잰다. 동기화 중 메모리는 새벽 동기화 동안 1분 간격으로 기록한다(`~/sync-mem.log`).
- 인증서 발급 몇 초 뒤부터 DigitalOcean·Hetzner의 스캐너가 접속했다. 인증서 투명성 로그를 보고 새 도메인을 훑는 자동 요청이고, 앱이 뜨기 전이라 Caddy 오류 로그에 `connection refused`로 남았다.
- 첫 동기화(2026-09-28 06:00): `SUCCESS`, 47분, 신규 12·갱신 1,112·실패 0. 차단 재시도 28회로 약 30분을 기다렸다. 자세한 결과는 `docs/kopis-daily-sync-plan.md`의 "배포 후 확인".
- 동기화 중 메모리(05:50~07:00, 1분 간격 67회): 앱 최대 491MiB / 1GiB(06:47, 끝날 때), PostGIS 최대 82MiB, 호스트 가용 최저 2,731MB(시작 전 2,771MB), 스왑은 33MB에서 늘지 않았다. 동기화가 메모리에 주는 부담은 작다.
- 프론트 주소 반영(2026-09-30): 프론트가 `https://showmoa.vercel.app`에 배포됐다. 환경 파일을 백업한 뒤 두 줄만 바꾸고(`APP_CORS_ALLOWED_ORIGINS=https://showmoa.vercel.app,http://localhost:3000`, `APP_OAUTH2_REDIRECT_URI=https://showmoa.vercel.app/oauth/callback`, 권한 `600 root` 유지) 앱 컨테이너만 다시 만들었다(`up -d --no-build --no-deps --force-recreate app`, 24초 만에 시작). 받은 값의 CORS 주소 끝 `/`는 뺐다(브라우저의 `Origin`에는 `/`가 없다). 로컬 프론트 개발용으로 `http://localhost:3000`도 함께 허용했다.
  - 서버 밖 확인: 두 주소는 사전 요청(OPTIONS)·GET 모두 200과 허용 헤더, 목록에 없는 주소는 403. 구글 로그인 시작은 `redirect_uri=https://showmoa-dev.duckdns.org/login/oauth2/code/google`로 넘어간다.
- 재빌드 중 메모리(2026-09-30, main #56 배포 `d0e8f27 -> 11fac97`, `deploy.sh` 약 1분 30초): 앱이 떠 있는 상태에서 코드가 바뀐 이미지를 빌드하는 동안 호스트 가용 메모리 최저 **636MB**, 스왑 최대 **209MB**. 약 7초 간격 13회 기록이라 실제 최저는 더 낮았을 수 있다. 첫 빌드(앱 없음, 최저 2,442MB)로 추정한 값(약 1.9GB)보다 훨씬 빠듯했다.
- prod 동거 판단: **지금 방식(서버에서 이미지 빌드)으로는 prod를 같은 VM에 두지 않는다.** prod 한 벌(앱·DB·캐시)은 0.6~1.1GB를 더 쓰므로, 재빌드 때 가용 메모리가 바닥나 스왑을 크게 쓰거나 메모리 부족으로 프로세스가 종료될 수 있다. 같은 VM에 두려면 이미지를 서버 밖(예: GitHub Actions)에서 빌드해 받아 오거나 VM 메모리를 늘려야 한다. 05 계획에서 정한다.
- 남은 것: 소셜 로그인(구글·카카오 콘솔에 백엔드 콜백 주소 등록 후 끝까지 확인).

## 6단계. 운영 절차와 가이드

**목표:** 다른 팀원이 문서만 보고 배포·갱신·복구할 수 있다.

**변경 파일:** `docs/docker/server-deploy-guide.md`(신규), `deploy/` 백업·배포 스크립트, `docs/docker/README.md`

**할 일**

1. 매일 `pg_dump -Fc`를 실행해 서버 안 별도 경로에 7일분을 보관하는 백업을 둔다(호스트 cron 또는 systemd timer). 백업 파일로 빈 DB에 복원하는 것을 한 번 확인한다.
2. **코드 갱신 배포와 실패 시 복구**를 스크립트(`deploy/deploy.sh`)로 만든다.
   - 배포 전: 지금 실행 중인 앱 이미지에 `previous` 태그를 붙여 보관하고, 배포할 커밋 SHA를 배포 기록 파일(서버 안, 날짜·SHA·결과)에 남긴다.
   - 배포: `git pull` → `compose.sh build app` → `compose.sh up -d app`. 새 번호 스키마 스크립트가 있으면 스크립트는 아무것도 바꾸지 않고 멈춘다. 사람이 백업 → pull → 번호 스크립트 적용 → 배포 스크립트 순서로 진행한다(자동 적용은 하지 않는다. 이미지를 되돌려도 DB는 되돌아가지 않으므로 사람이 호환성을 판단한다).
   - 성공 판정: 로그를 눈으로 보지 않고 HTTP 응답으로 판단한다. 정해진 시간 안에 앱이 응답하면(예: 컨테이너 네트워크 안에서 `/v3/api-docs`가 200) 성공으로 기록한다.
   - 실패하면 `previous` 이미지로 앱을 다시 띄우고, 저장소를 이전 SHA로 되돌린다.
   - **스키마 변경이 있는 배포는 이전 앱과 호환되는지 따로 확인한다.** 이미지를 되돌려도 DB는 되돌아가지 않는다. 컬럼 추가처럼 이전 앱이 그대로 동작하는 변경이 아니면(컬럼 삭제·이름 변경, `NOT NULL` 추가 등), 이미지만 되돌려서는 복구되지 않는다. 이 경우 배포 전 백업으로 DB를 복원하는 절차까지 가이드에 적는다.
3. `server-deploy-guide.md`를 쓴다: 서버 준비(3단계), 첫 배포, 코드 갱신 배포와 복구(2번), 로그 보기, 백업·복원, 비밀번호 교체.
4. 비밀번호 교체 절차를 가이드에 적고 한 번 실제로 해 본다.
   - DB: `POSTGRES_PASSWORD`는 볼륨을 처음 만들 때만 적용된다. DB 안에서 `ALTER USER`로 먼저 바꾸고, 환경 파일을 같은 값으로 고친 뒤 앱을 다시 띄운다.
   - Valkey: 환경 파일을 고치고 `compose.sh up -d`로 Valkey와 앱 컨테이너를 다시 만든다.
5. `docs/docker/README.md`의 확정된 결정·미정 결정·계획 상태를 이 문서에 맞게 고친다.

**확인 체크리스트**

- [ ] 백업 파일이 매일 생기고 7일이 지난 파일은 지워진다.
- [x] 백업 파일로 빈 DB에 복원해 행 수가 맞는다.
- [ ] 배포 기록 파일에 배포한 커밋 SHA와 결과가 남는다.
- [ ] 일부러 시작에 실패하는 설정으로 배포해 보면, HTTP 판정이 실패하고 `previous` 이미지로 복구돼 서비스가 다시 응답한다.
- [ ] 비밀번호를 한 번 바꾼 뒤에도 앱이 정상 연결된다.
- [ ] 저장소에 커밋된 서버 설정에 비밀값이 없다.
- [ ] 가이드만 보고 다른 팀원이 코드 갱신 배포를 할 수 있다.

**진행 기록**

작은 단위로 나눠 로컬에서 시험한 뒤 서버에 적용한다: ① 백업·복원 확인 ② 배포·복구 ③ 비밀번호 교체 ④ 가이드·README ⑤ 서버 적용. 로컬 시험은 원격 Docker 안의 격리 환경(docker-in-docker)에서 서버와 같은 경로·이름으로 한다. 기존 로컬 DB 컨테이너·볼륨과 분리된다.

- ① 백업·복원 확인(2026-09-28, 로컬): `deploy/backup.sh`(매일 `pg_dump -Fc`, 목차를 읽어 확인한 뒤에만 완성 파일로 남김, 7일 보관), `deploy/restore-test.sh`(임시 DB에 복원해 테이블별 행 수 비교 후 임시 DB 삭제), `deploy/findtheatre.cron`(매일 03:30 root). 확인한 것:
  - 백업 파일이 생기고 폴더 700, 파일 600(root만 읽음).
  - 복원 비교에서 6개 테이블 행 수가 같고, 백업 뒤에 행을 추가하면 그 테이블에 `<- 다름`이 붙는다. 임시 DB는 남지 않는다.
  - 보관: 168시간(7일) 된 파일은 지워지고 167시간 된 파일과 백업 이름이 아닌 파일은 남는다.
  - DB를 멈추고 실행하면 종료 코드 1이고, 파일 수가 그대로이며 `.partial` 파일이 남지 않는다.
  - cron 실행과 서버 실제 데이터 복원은 ⑤에서 확인한다.
- ② 배포·복구(2026-09-28, 로컬): `deploy/deploy.sh`. 결과는 `/var/log/findtheatre/deploy.log`에 `시각 결과 브랜치 이전커밋 -> 새커밋 설명` 한 줄로 남는다. 격리 환경 안의 가짜 원격 저장소에 시험 커밋을 올려 확인했다.
  - 안전장치: 서버 저장소에 커밋하지 않은 변경이 있거나, root가 아니거나, 다른 배포가 진행 중이면 아무것도 바꾸지 않고 멈춘다.
  - 변경 없는 배포: `SUCCESS`, 컨테이너 그대로.
  - 코드 변경 배포: `SUCCESS`(빌드·교체 35초). 새 코드의 시작 로그 확인, 직전 이미지는 `previous` 태그로 남는다.
  - 컴파일 오류 커밋: `FAIL_BUILD`. 실행 중인 앱은 그대로 응답하고 저장소는 이전 커밋으로 돌아간다.
  - 시작 시 예외를 던지는 커밋: 180초 판정 실패 → `ROLLBACK`(전체 216초). `previous` 이미지와 이전 커밋으로 돌아가 다시 200. 실패 원인 줄(`ERROR`, 예외, `Caused by`)을 골라 보여준다. 처음에는 마지막 30줄을 보여줘 원인이 잘렸고, 고친 뒤 다시 확인했다.
  - 번호 스키마 스크립트가 든 커밋: `STOP_SCHEMA`, 저장소·이미지 그대로. 수동 절차(백업 → pull → 적용 → 배포 스크립트)로 `SUCCESS`. 이 경우 기록의 이전 커밋이 새 커밋과 같고, 시작에 실패하면 이미지만 되돌아가고 DB는 새 스키마로 남는다.
  - 이미지는 `latest`·`previous` 두 개만 남고 실패한 이미지는 다음 성공 때 지워진다. 빌드 캐시(Gradle 의존성 포함)는 1.6GB였다. 서버 디스크 여유는 ⑤에서 확인한다.
  - 배포 스크립트 자신이 바뀐 커밋은 그 배포는 이전 스크립트로 끝나고 다음 배포부터 새 스크립트가 쓰인다.
- main 반영(2026-09-29): #47~#50(공연 상태 실시간 계산, 지역 검색 우선순위, 찜 API, openRun)을 이 브랜치에 병합했다(`99e94fc`, 충돌 없음, main과 다른 코드는 yml 주석뿐). 첫 번호 스키마 스크립트 `docs/sql/001_wishlist_indexes.sql`(인덱스 2개)이 들어왔다. 격리 환경에서 서버와 같은 절차로 미리 확인했다: 배포 스크립트가 `STOP_SCHEMA`로 멈춤 → 백업 → pull → `001` 적용(종료 코드 0) → 배포 스크립트 `SUCCESS`(44초). 인덱스 2개 생성, 공연 목록 200, 찜 목록 비로그인 401, 찜 API 3개 경로가 문서에 있다. 개발 서버에는 ⑤에서 같은 절차로 적용하고 `docs/sql/README.md` 적용 기록에 남긴다.
- ⑤ 서버 적용 — 첫 배포(2026-09-29, 개발 서버): 프론트가 요청한 재배포를 위해 main #51~#53(인기 순위 API, 공연 목록 `theatre`, 찜 캘린더 장르)을 추가로 병합했다(`5d7ccb2`, 충돌 없음, 스키마 변경 없음). 서버 `cefad99`에서 pull → `backup.sh`(1.1MB) → `001` 적용(종료 코드 0, 인덱스 2개) → `deploy.sh`.
  - **첫 `deploy.sh`가 `previous` 태그에서 멈췄다.** 실행 중인 컨테이너의 이미지(`aa6a...`)가 이미지 목록에 없었다. 서버 Docker는 containerd 이미지 저장소(`io.containerd.snapshotter.v1`)를 쓴다. 이 저장소에서는 같은 태그로 다시 빌드하는 순간 이전 이미지를 ID로 찾을 수 없고, 실행 중인 컨테이너가 쓰고 있어도 마찬가지다(원격 Docker 29.6에서 재현). 컨테이너를 띄운 뒤 누군가 up 없이 build만 한 흔적으로 본다(`latest`는 `0dab...`, 2일 전). 격리 환경 시험에서는 컨테이너와 `latest`가 같아 드러나지 않았다.
  - 조치(`9460674`): 이미지 확인과 `previous` 태그를 저장소 갱신 전으로 옮기고, 이미지가 없으면 아무것도 바꾸지 않고 멈추며 `compose.sh up -d --no-build --force-recreate app`을 안내한다. 같은 이미지·up 없이 재빌드·재기동 후 세 경우를 확인했다. 첫 시도는 저장소를 이미 `5d7ccb2`로 옮긴 뒤 멈췄지만 앱·DB에는 변화가 없었다.
  - 서버에서 안내대로 앱을 `latest`로 다시 띄운 뒤 `deploy.sh`: `SUCCESS 5d7ccb2 -> 9460674`. 확인: `/api/performances/popular` 200, 공연 목록에 `theatre`·`openRun`, `state`가 `ENDED` 같은 영문 코드, `/api/wishlists/calendar`가 API 문서에 있다.
  - 가이드(④)에 적을 것: 서버에서 `compose.sh build app`만 따로 실행하지 않는다. 이미지를 다시 빌드하면 곧바로 `up`까지 하거나 `deploy.sh`를 쓴다.
  - 이후 배포(2026-09-30): main #56(공연 목록·검색 정렬)을 병합(`11fac97`)해 `deploy.sh`로 배포 `SUCCESS d0e8f27 -> 11fac97`. 스키마 변경 없음. 서버 밖 확인: 공연 목록 5,506건·서울 검색 2,309건을 전체 페이지로 받아 중복 0, 종료된 공연이 모두 뒤에 있다. 재빌드 중 메모리는 5단계 진행 기록.
- ③ 비밀번호 교체(2026-10-02, 로컬 격리 환경): `deploy/rotate-password.sh db|redis`. 새 값을 무작위로 만들어 화면에 출력하지 않고 환경 파일에만 쓴다. DB는 컨테이너 안 소켓 접속으로 `ALTER USER`를 먼저 실행하고, 그 뒤에 환경 파일을 백업·교체한다. 바뀐 값을 쓰는 컨테이너를 다시 만들고, 없는 계정으로 로그인 요청을 보내 DB 조회와 Valkey 기록을 모두 거친 응답이 4xx인지로 연결을 확인한다. 성공하면 백업을 지운다.
  - DB 교체: 23초, 확인 요청 401. 옛 비밀번호로는 `password authentication failed`, 새 비밀번호로는 접속된다. 환경 파일 권한 `600 root` 유지, 백업 삭제.
  - Valkey 교체: 27초, 확인 요청 401. 옛 비밀번호는 `WRONGPASS`, 새 비밀번호는 `PONG`. 저장된 로그인 토큰·인증코드는 사라진다(Valkey에 영속 볼륨이 없다).
  - DB를 멈추고 DB 교체를 실행하면 종료 코드 1이고, 환경 파일이 그대로이며 백업도 남지 않는다. 처음에는 `ALTER USER` 전에 백업을 만들어 실패해도 비밀값이 든 백업이 남았고, 순서를 바꾼 뒤 확인했다.
  - 인자가 없거나 틀리면, root가 아니면 거부한다.
  - 서버에서 실제로 한 번 바꿔 보는 것(체크리스트)은 서비스가 수십 초 멈추므로 프론트와 시간을 맞춰 진행한다.
- 검토 피드백 반영(2026-10-02, 로컬 격리 환경):
  - 비밀번호 교체: DB 비밀번호를 바꾼 뒤 환경 파일 백업·교체가 실패하면 새 비밀번호가 어디에도 남지 않았다(임시 파일이 종료 시 지워짐). 백업과 새 환경 파일을 DB 변경 전에 만들고 내용을 확인한다. 교체가 실패하면 DB 비밀번호를 원래 값으로 되돌리고, 되돌리기도 실패하면 새 값이 든 파일(`app.env.new-...`, `600 root`)을 남기고 복구 명령을 안내한다. 시험용 `mv`로 실패를 만들어 확인했다: 교체 실패 → 자동 복귀(환경 파일 비밀번호로 접속, 남는 파일 없음), 교체·복귀 모두 실패 → 남은 파일의 값으로만 접속, 안내대로 옮기면 정상.
  - 복원 확인: 행 수가 다른 테이블이 있으면 종료 코드 1로 끝난다(전에는 표시만 하고 0). 백업 직후 0, 행 추가 뒤 1을 확인했다.
  - 배포 성공 판정: `/v3/api-docs`는 DB·Valkey 없이도 200이라, 없는 계정 로그인 요청(DB 조회 + Valkey 기록)이 4xx인지까지 본다(`lib.sh`의 `app_ready`). 같은 계정으로 반복하면 로그인 잠금(429)이 걸려 DB 조회를 건너뛰므로 매번 다른 이메일을 쓴다. Valkey 비밀번호를 틀리게 넣은 커밋은 앱이 뜨고 문서도 200이지만 확인 요청 500으로 `ROLLBACK`됐다(전에는 `SUCCESS`였을 경우).
  - 서버에서 만든 추적되지 않는 파일이 새 커밋과 겹쳐 병합이 거부되면 기록 없이 멈췄다. `FAIL_PULL`을 기록하고 저장소·앱 그대로 멈춘다.
  - 남은 서버 확인: 코드 갱신 후 백업 cron 등록·실행, 실제 데이터 복원, 비밀번호 교체 한 번, 9월 28일 이후 동기화 결과 기록. 로컬 시험은 서버 확인으로 보지 않는다.
- 2차 검토 피드백 반영(2026-10-02, 로컬 격리 환경):
  - 비밀번호 교체: DB 비밀번호를 바꾼 직후 환경 파일 교체 전에 프로세스가 중단되면(Ctrl+C, SSH 끊김, SIGTERM) 종료 처리가 새 값 파일을 지웠다. 진행 단계(준비 → DB 변경 중 → 교체 완료)에 따라 남길 파일을 정한다. DB 변경을 시작한 뒤 교체나 원복이 확인되기 전에 끝나면 새 값 파일과 이전 환경 파일을 모두 남기고, 같은 명령을 다시 실행하라고 안내한다. 다시 실행하면 소켓 접속으로 DB 비밀번호를 새로 정하므로 지금 비밀번호를 몰라도 맞춰진다. 확인: DB 변경 직후 SIGTERM → 종료 코드 130, 두 파일이 남고 DB는 새 값 파일의 비밀번호, 다시 실행하면 정상. 준비 단계에서 중단 → 남는 파일 없음. Valkey 교체 정상.
  - 복원 확인: 행 수 조회가 프로세스 치환 안에서 실패하면 비교 결과가 비어 "일치"와 0으로 끝났다. 양쪽 조회를 따로 저장하며 실패와 빈 결과를 확인하고, 비교 결과가 비어도 실패로 처리한다. 확인: 정상 0, 조회 실패 1, 임시 DB 남지 않음.
- 3차 검토 피드백 반영(2026-10-02, 로컬 격리 환경): `ALTER USER`가 실패로 끝나도 변경은 적용됐을 수 있는데(적용 직후 연결이 끊긴 경우 등), "그대로"로 보고 새 값 파일을 지웠다. 실패하면 원래 값으로 다시 설정해 확인되면 파일을 정리하고, 그것도 실패하면 DB 상태를 알 수 없으므로 두 파일을 남기고 다시 실행하라고 안내한다. 확인: 첫 `ALTER`를 실제로 적용한 뒤 실패로 보고하게 하면 원래 값으로 돌아가고 남는 파일 없음. DB가 꺼져 있으면 두 파일이 남고, DB를 켠 뒤 다시 실행하면 정상. 이 때문에 DB가 꺼져 있을 때 파일이 남지 않던 이전 동작(R3)은 바뀌었다.
- 4차 검토 피드백 반영(2026-10-02, 로컬 격리 환경): 환경 파일 교체가 실패하고 DB 원복도 실패로 끝나면 "DB는 새 비밀번호"라고 단정하고 새 값 파일을 옮기라고 안내했다. 원복이 적용된 뒤 실패로 보고됐다면 DB는 원래 값이라 안내대로 하면 어긋난다. 이 경우도 단정하지 않고 두 파일을 남겨 다시 실행하게 한다(교체 실패 원인을 먼저 해결하라는 안내 추가). 확인: 원복이 적용된 뒤 실패로 보고 → DB는 실제로 원래 값, 두 파일 보존, 다시 실행하면 정상. DB가 꺼져 원복 실패 → DB는 새 값, 두 파일 보존, DB를 켜고 다시 실행하면 정상. 어느 경우든 같은 안내로 복구된다.
- ⑤ 서버 확인(2026-10-02, 개발 서버):
  - 코드 받기: `deploy.sh`로 `SUCCESS 11fac97 -> a27686b`(스크립트·문서만 바뀌어 앱 그대로). 디스크 29GB 중 18GB 여유.
  - 실제 데이터 백업·복원: `backup.sh` 1.1MB, `restore-test.sh`로 임시 DB에 복원해 6개 테이블 행 수 일치(공연 5,614, 예매처 9,517, 소개 이미지 7,873, 극장 1,084, 사용자 10, 찜 26), 종료 코드 0. 가입·찜 데이터가 생겨 서버 밖 백업 결정(미정 표)이 필요해졌다.
  - 백업 cron: `/etc/cron.d/findtheatre`를 설치했지만 **cron이 설치돼 있지 않았다**(GCP Ubuntu 이미지, `dpkg -l cron`이 `un`). `apt-get install -y cron`으로 설치했고 `active`·`enabled`(재부팅 후 자동 시작). 같은 cron 파일을 시각만 바꿔 2분 뒤 실행하게 한 시험 파일로 cron 환경에서의 실행을 확인했다: 02:25:01 `(root) CMD (... backup.sh ...)`, `backup.log`에 `백업 완료`(1.1MB). 시험 파일은 지웠다. 매일 생기고 7일 지난 파일이 지워지는지는 며칠 뒤 확인한다. 가이드의 서버 준비에 cron 설치·활성화를 넣는다.
  - 동기화 결과: 10월 1일 `SUCCESS`(23분, 차단 재시도 7회). 9월 29일은 그날 오전 로그로 남긴 기록에 `SUCCESS`(35분)가 있다. 9월 30일은 확인 전에 배포로 앱 컨테이너가 새로 만들어져 로그가 없어 결과를 알 수 없다(DB로 실행만 확인). 날짜별 표는 `docs/kopis-daily-sync-plan.md`.

## 7단계. 감시와 알림

**목표:** 서버, 매일 동기화, 백업이 멈추면 사람이 로그를 보지 않아도 알 수 있다. **04는 이 단계까지 마쳐야 완료로 본다.**

**변경 파일:** `build.gradle`(Actuator), `application.yml`, `SecurityConfig`(상태 경로 공개), `docker-compose.server.yml`(앱 healthcheck), `deploy/` 백업·배포 스크립트

**할 일**

1. **상태 확인 경로.** Spring Boot Actuator를 추가하고 `health`만 공개한다. 외부 응답에는 `UP`/`DOWN`만 보이고 세부 정보는 숨긴다. DB·Valkey 연결이 끊기면 `DOWN`(503)이 된다. 6단계 배포 스크립트의 성공 판정과 앱 컨테이너의 Compose healthcheck도 이 경로를 쓴다. 공통 설정과 보안 설정을 바꾸는 코드 변경이라 PR로 리뷰받는다.
2. **외부 접속 감시.** 서버 밖의 무료 감시 서비스(예: UptimeRobot)가 `https://showmoa-dev.duckdns.org/actuator/health`를 5분마다 확인하고, 실패하면 알린다. 서버 안에서 서버를 감시하면 서버가 통째로 멈췄을 때 알림도 함께 멈추므로 밖에서 본다.
3. **동기화·백업 누락 알림.** 매일 동기화 결과가 `SUCCESS`가 아니거나 백업이 실패하면 알린다. "실패했다"뿐 아니라 "돌지 않았다"도 잡아야 하므로, 작업이 끝날 때 감시 서비스에 신호를 보내고 정해진 시간 안에 신호가 오지 않으면 알리는 방식(heartbeat)을 우선 검토한다. `docs/kopis-daily-sync-plan.md`의 범위 밖 항목 "실패 알림(Slack 등)"을 여기서 다룬다.
4. 알림을 받을 곳(팀 Slack, 메일 등)과 감시 서비스는 팀이 정한다.

**확인 체크리스트**

- [ ] 외부에서 `/actuator/health`가 200과 `UP`만 돌려주고, 다른 Actuator 경로는 응답하지 않는다.
- [ ] DB 컨테이너를 멈추면 `health`가 503 `DOWN`이 되고, 다시 켜면 `UP`으로 돌아온다.
- [ ] 앱 컨테이너를 멈추면 외부 감시가 정해진 시간 안에 알림을 보낸다.
- [ ] 동기화 결과를 일부러 실패시키거나 신호를 보내지 않으면 알림이 온다. 백업도 같다.
- [ ] 배포 스크립트와 앱 healthcheck가 `/actuator/health`를 쓴다.

## 진행 상황

**상태(2026-10-02): 6단계 진행 중. 개발 서버는 `chore/dev-server-deploy` 브랜치의 `a27686b`(main #56까지 포함)로 HTTPS 서비스 중이고, 프론트 `https://showmoa.vercel.app`의 CORS를 허용했다. 5단계는 소셜 로그인(콘솔 redirect URI 등록 후 확인)만 남았다. 6단계는 스크립트를 로컬 격리 환경에서 시험했고(검토 피드백 4회 반영), 서버에서 실제 데이터 백업·복원과 cron 실행을 확인했다. 비밀번호 교체 서버 확인, 서버 배포 가이드, 서버 밖 백업 결정이 남았다. 7단계(감시·알림)는 계획 상태다. 남은 작업은 아래 "남은 작업 순서"를 따른다.** 이전 상태: 5단계 진행 중(2026-09-28, 서버 배포 커밋 `cefad99`). 결정 변경(GCP·컨테이너·Caddy·dev 먼저)을 반영해 계획을 다시 썼다(2026-09-27). 계획 검토에서 받은 지적을 반영했다: 프록시 신뢰값에 빈 문자열을 쓰지 않고 CIDR로 적음, 이미지에서 `application-local.yml` 제외, 프론트 주소를 첫 기동 전에 임시값으로 넣음, 메모리를 세 상황에서 측정, 배포 실패 시 이전 이미지로 복구.

## 남은 작업 순서 (2026-10-02)

앞 단계가 끝나야 다음 단계에서 문제가 생기지 않도록 순서를 정했다. 같은 단계 안의 항목은 동시에 해도 된다. 서버 명령은 사람이 실행하고 결과를 이 문서에 기록한다.

**모든 서버 작업에 지키는 규칙**

- 05:50부터 그날 동기화가 끝났다는 로그를 확인할 때까지는 배포·재기동·비밀번호 교체를 하지 않는다. 앱이 다시 시작되면 진행 중인 동기화가 기록 없이 끊기고, 06:00에 앱이 뜨는 중이면 그날 실행을 건너뛴다. 실행 시간 한도(110분, `KopisSyncScheduler.TIME_LIMIT`)는 새 KOPIS 호출을 시작하지 않는 기준일 뿐이라 07:50에 정확히 끝난다는 보장이 없다. 그래서 시각이 아니라 종료 로그로 판단한다. 아래 명령에 `완료`·`일부 실패`·`중단` 중 하나가 나와야 한다. 예상하지 못한 예외로 끝나면 스프링의 `Unexpected error` 줄이 대신 나온다. 08:00이 지나도 아무 줄도 없으면 배포하지 말고 원인을 먼저 본다.

  ```bash
  sudo deploy/compose.sh logs --since "$(TZ=Asia/Seoul date +%F)T06:00:00+09:00" app \
    | grep -E "KOPIS 일일 동기화 (완료|일부 실패|중단)|Unexpected error occurred in scheduled task"
  ```

- 03:30 전후 몇 분(백업)도 피한다.
- 배포하면 앱 컨테이너가 새로 만들어져 앱 로그가 사라진다. 로그에서 확인할 것(동기화 결과 등)은 배포 전에 뽑아 둔다.
- 서비스가 멈추는 작업(비밀번호 교체, 브랜치 전환 배포)은 프론트에 시각을 미리 알린다.

**A. 지금 (서버를 바꾸지 않는다)**

- [x] "KOPIS에 없음" 7건(10월 1일 동기화)의 공연 ID를 로그에서 뽑아 실제로 KOPIS에서 사라졌는지 확인한다. 다음 배포 때 로그가 사라지므로 가장 먼저 한다. → 2026-10-02: 7건 모두 KOPIS 상세 API에서 `NODATA`. 찜 0건. 재등록 중복은 기존 1건에 추정 1건이 더해졌다(동기화 계획 후속 과제 8). 기록은 `docs/kopis-daily-sync-plan.md`의 10월 1일 행.
- [ ] 6단계 ④: `docs/docker/server-deploy-guide.md`를 쓰고 `docs/docker/README.md`를 고친다. 서버 준비(cron 설치·활성화 포함), 첫 배포, 코드 갱신 배포, 스키마 변경 배포, 실패와 복구, 로그 보기, 백업·복원, 비밀번호 교체(상태가 불명확하면 다시 실행), 하지 말 것(`compose.sh build app`만 따로 실행, 동기화 시간대 배포), 아래 D의 브랜치 전환 절차를 담는다. 배포 브랜치 PR에 함께 넣는다.

**B. 팀에 요청 (A와 동시에, 답을 받는 대로 진행)**

- [ ] 알림 받을 곳(Slack·메일)과 감시 서비스 계정 주인 → F
- [ ] 백업을 서버 밖에도 보관할지 → 정해지면 별도 작업. GCS를 쓰면 VM 서비스 계정에 저장소 쓰기 권한이 필요하고, VM 접근 범위(access scope)를 바꾸려면 VM을 멈춰야 한다
- [ ] 비밀번호 교체를 할 시각(약 1분 멈춤, 로그인 풀림) → E
- [ ] 구글·카카오 콘솔에 백엔드 콜백 주소 등록 → 5단계 소셜 로그인 확인
- [ ] 가이드로 배포를 직접 해 볼 팀원 → D 이후

**C. 배포 브랜치 PR**

- [ ] 브랜치의 로컬 커밋을 push하고, 가이드를 포함해 PR을 올린다(squash 병합 제안).
- [ ] 리뷰 중 main에 다른 PR이 병합되면 브랜치에 main을 한 번 더 병합해 서버에 배포한다. 리뷰 기간을 짧게 해서 이 반복을 줄인다.
- [ ] 7단계 Actuator PR은 이 PR이 병합된 뒤에 올린다. 먼저 병합되면 배포 브랜치에 main을 다시 병합해야 한다.

**D. 서버를 main으로 전환 (C 병합 직후, 동기화 시간대 밖)**

서버의 로컬 `main`은 clone한 때의 옛 커밋이다. `git checkout main` 후 바로 `deploy.sh`를 실행하면 이미 적용한 `001` 스크립트를 새 변경으로 보고 `STOP_SCHEMA`로 멈춘다. 그래서 로컬 `main`을 원격과 맞춘 뒤 배포한다.

그런데 맞추고 나면 `deploy.sh`는 같은 커밋끼리 비교하므로 스키마 검사가 항상 비어 통과한다. main에 아직 적용하지 않은 번호 SQL이 있어도 잡지 못한다. 그래서 **전환하기 전에** 지금 서버가 실행 중인 커밋(배포 브랜치)과 `origin/main` 사이를 `deploy.sh`와 같은 조건으로 직접 비교한다.

```bash
cd /opt/findtheatre/repo
git status --short                 # 비어 있어야 한다
git fetch
git log -1 --format='%h %s' HEAD   # 지금 실행 중인 커밋(배포 브랜치의 마지막 배포)
git diff --name-only HEAD origin/main -- 'docs/sql/[0-9]*.sql'   # 비어 있어야 아래로 진행
```

- 마지막 줄의 출력이 **비어 있으면** 서버 DB에 더 적용할 스키마 변경이 없다. 전환하고 배포한다.

  ```bash
  git checkout -B main origin/main   # 로컬 main을 원격 main으로 맞춘다
  sudo deploy/deploy.sh              # 코드 차이가 없으면 다시 빌드만 하고 SUCCESS로 끝난다
  ```

- **파일이 나오면** 전환하지 않는다. 가이드의 "스키마 변경이 있는 배포" 절차(백업 → 그 SQL 적용 → 확인)를 먼저 마친 뒤 위 두 줄을 실행한다. 전환 뒤에는 `deploy.sh`가 이 변경을 다시 잡지 않으므로 순서를 바꾸지 않는다.

- [ ] 전환 전 비교 결과(비어 있음 또는 적용한 SQL)를 기록한다.
- [ ] `deploy.log`에 `SUCCESS main ...`이 남고 서버 밖에서 API가 정상이다.
- [ ] 원격의 `chore/dev-server-deploy` 브랜치를 지운다(squash 병합 뒤에는 더 쓰지 않는다).
- [ ] 이후 배포는 main에 PR이 병합될 때마다 `sudo deploy/deploy.sh` 한 번이다.
- [ ] 팀원 한 명이 가이드만 보고 배포를 해 본다(6단계 체크리스트).

**E. 서버 비밀번호 교체 (B에서 정한 시각, D 이후)**

- [ ] 교체 직전에 백업한다(`sudo deploy/backup.sh`).
- [ ] `sudo deploy/rotate-password.sh db`, `sudo deploy/rotate-password.sh redis`를 한 번씩 실행하고, 서버 밖에서 API와 로그인을 확인한다(6단계 체크리스트).

**F. 7단계 감시와 알림 (D 이후)**

1. [ ] Actuator PR(main에서 새 브랜치): `health`만 공개하고 세부 정보는 숨긴다. 메일 상태 검사는 끈다(켜 두면 검사할 때마다 Gmail에 접속한다). Prometheus 지표는 이 단계에서 열지 않는다(성능 테스트는 로컬에서 한다).
2. [ ] 배포 구성 PR: Caddy에서 `/actuator/health` 외 `/actuator/*`를 막고, `deploy.sh` 판정과 앱 Compose healthcheck를 `/actuator/health`로 바꾼다.
3. [ ] 외부 접속 감시를 설정한다(B의 알림 받을 곳 필요).
4. [ ] 동기화·백업 신호(heartbeat): `backup.sh`가 끝날 때, 앱이 동기화를 `SUCCESS`로 끝낼 때 신호를 보낸다. 신호 주소는 환경 파일에 둔다. 배포로 로그가 사라지는 문제 때문에 동기화 결과를 남길 곳도 여기서 정한다.
5. [ ] 7단계 체크리스트 시험(DB 중지 시 503, 앱 중지 시 알림, 신호 누락 시 알림). DB를 멈추는 시험은 로컬 격리 환경에서 먼저 한다.
6. [ ] 시험이 끝나면 로컬 격리 환경(`ft-sim`)을 지운다. 안에 로컬 `.env`의 외부 키 사본이 있다.

**G. 성능 테스트 (기능 마감 뒤)**

- k6를 Mac에서 실행해 개발 서버의 공연 검색·필터와 지도 조회 기준선을 잰다. KOPIS API는 대상에서 뺀다. 프론트에 시각을 알리고 짧게 하며, 동기화·백업 시간대를 피한다.
- Prometheus·Grafana는 로컬에서만 띄운다. 서버는 재빌드 중 가용 메모리가 636MB까지 내려가 여유가 없다.
- 데이터가 공연 5천 건 규모라 인덱스 효과는 작게 나올 수 있다. 인덱스 실험은 데이터를 늘린 시험 DB에서 한다.

**H. 운영 서버 (05)**: 04 완료(7단계까지) 뒤. 같은 VM에 두지 않는다는 판단(5단계 기록)에서 시작한다.
