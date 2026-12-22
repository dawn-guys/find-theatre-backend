# 환경변수와 프로필

로컬·개발 서버·운영 서버는 같은 `application.yml`을 쓰고, 환경마다 **환경변수 값과 활성 프로필만** 다르다. 이 문서가 변수 목록의 기준이며, `.env.example`과 서버 환경 파일은 이 목록을 따른다.

## 값이 들어오는 경로

| 환경 | 값을 두는 곳 | 비고 |
| --- | --- | --- |
| 로컬 | 프로젝트 루트 `.env` | `application.yml`이 `optional:file:.env[.properties]`로 읽는다. Git에서 제외됨 |
| 개발·운영 서버 | 서버 환경 파일 `/etc/findtheatre/app.env` | Compose가 `env_file`로 앱 컨테이너의 OS 환경변수로 주입한다. Compose 변수 치환(DB·Valkey 초기 비밀번호, 도메인)도 `--env-file`로 같은 파일을 읽는다. 명령은 `deploy/compose.sh`로 실행한다(04) |

- 우선순위: OS 환경변수 > `.env` > `application.yml`의 기본값. 셸에 같은 이름의 변수가 있으면 `.env`보다 셸 값이 쓰인다.
- Git에서 제외된 `application-local.yml`에 같은 설정 키가 있으면 그 값이 가장 우선한다. 개인별 로그 레벨 같은 설정만 두고, 아래 변수로 옮긴 값은 남기지 않는다.

## 변수 목록

"필수"는 값이 없으면 앱이 시작되지 않는다는 뜻이다. "서버 필수"는 dev·prod 서버에서 값이 없으면 앱이 시작되지 않는다는 뜻이다(로컬은 기본값이 있거나 비워도 된다). "기능 사용 시"는 비워도 앱은 뜨지만 해당 기능이 동작하지 않는다.

### DB·캐시

| 변수 | 비밀 | 필수 여부 | 기본값 | 설명 |
| --- | --- | --- | --- | --- |
| `DB_HOST` | 아니오 | 선택 | `localhost` | Postgres 호스트 |
| `DB_PORT` | 아니오 | 선택 | `5432` | Postgres 포트. 로컬에서는 Compose 공개 포트와 같은 값 |
| `DB_NAME` | 아니오 | 필수 | 없음 | DB 이름. 로컬 Compose의 `POSTGRES_DB`도 이 값으로 채운다 |
| `DB_USERNAME` | 아니오 | 필수 | 없음 | DB 사용자 |
| `DB_PASSWORD` | 예 | 필수 | 없음 | DB 비밀번호 |
| `REDIS_HOST` | 아니오 | 선택 | `localhost` | Valkey 호스트 |
| `REDIS_PORT` | 아니오 | 선택 | `6379` | Valkey 포트 |
| `REDIS_PASSWORD` | 예 | 필수 | 없음 | Valkey 비밀번호. 모든 환경에서 인증을 켠다 |

### 인증

| 변수 | 비밀 | 필수 여부 | 기본값 | 설명 |
| --- | --- | --- | --- | --- |
| `JWT_SECRET` | 예 | 필수 | 없음 | 32바이트 이상. 짧으면 시작 시 `WeakKeyException`. 생성: `openssl rand -base64 32`. 환경마다 다른 값 |
| `GOOGLE_CLIENT_ID` | 예 | 필수 | 없음 | 구글 OAuth2 클라이언트 |
| `GOOGLE_CLIENT_SECRET` | 예 | 필수 | 없음 | |
| `KAKAO_CLIENT_ID` | 예 | 필수 | 없음 | 카카오 OAuth2 클라이언트(REST API 키) |
| `KAKAO_CLIENT_SECRET` | 예 | 필수 | 없음 | |
| `APP_OAUTH2_REDIRECT_URI` | 아니오 | 서버 필수 | local: `http://localhost:3000/oauth/callback` | 소셜 로그인 후 돌아갈 프론트 주소 |
| `APP_CORS_ALLOWED_ORIGINS` | 아니오 | 서버 필수 | local: `http://localhost:3000` | 허용할 프론트 origin. 여러 개면 쉼표로 구분 |

OAuth 클라이언트 값이 비어 있으면 Spring Security가 시작 단계에서 실패하므로, 소셜 로그인을 쓰지 않는 로컬에서도 값이 있어야 한다.

### 외부 서비스

| 변수 | 비밀 | 필수 여부 | 기본값 | 설명 |
| --- | --- | --- | --- | --- |
| `KOPIS_API_KEY` | 예 | 서버 필수 | 빈 값 | KOPIS 공연 데이터. 서버는 매일 동기화로 공연을 채우므로 반드시 필요하고, 시작할 때 키를 확인해 없거나 KOPIS가 키 오류를 돌려주면 시작하지 않는다(KOPIS 장애 시에는 경고만). 로컬은 적재할 때만 필요([KOPIS 가이드](../kopis-import-guide.md)) |
| `MAIL_USERNAME` | 예 | 기능 사용 시 | 빈 값 | 이메일 인증·비밀번호 찾기용 SMTP 계정 |
| `MAIL_PASSWORD` | 예 | 기능 사용 시 | 빈 값 | SMTP 앱 비밀번호 |
| `NAVER_MAP_CLIENT_ID` | 예 | 기능 사용 시 | 빈 값 | 네이버 지도(NCP Maps) |
| `NAVER_MAP_CLIENT_SECRET` | 예 | 기능 사용 시 | 빈 값 | |
| `HOLIDAY_API_KEY` | 예 | 기능 사용 시 | 빈 값 | 공휴일 조회(공공데이터포털 한국천문연구원 특일 정보). 일반 인증키는 Encoding·Decoding 어느 쪽을 넣어도 된다. 없으면 `GET /api/holidays`가 503을 돌려준다 |
| `FIREBASE_CREDENTIALS_PATH` | 아니오(경로) | 기능 사용 시 | 빈 값 | Firebase 서비스 계정 JSON 경로. 서버 예시는 `/run/secrets/firebase/<파일명>.json`이다. 비워 두면 로그 발송기를 쓴다 |
| `APP_FRONT_BASE_URL` | 아니오 | 서버 필수 | local: `http://localhost:3000` | 웹 푸시 클릭 주소의 앞부분을 끝 슬래시 없이 지정한다. 공연 상세 경로 `/detail/{performanceId}`를 붙인다. 키 설정과 관계없이 서버에서 빠지면 앱이 시작되지 않는다 |

Firebase 서비스 계정 JSON은 Git에 커밋하지 않는다. 서버 호스트의 `/etc/findtheatre/firebase` 디렉터리는 소유자·그룹 `root:10001`, 권한 `750`으로 만들고, 키 파일은 `root:10001`, 권한 `640`으로 둔다.
Compose는 디렉터리를 앱의 `/run/secrets/firebase`에 읽기 전용으로 마운트한다. Dockerfile의 앱 사용자 UID는 `10001`이며, Compose가 보조 그룹 `10001`을 부여해 키를 읽을 수 있게 한다. 경로를 지정한 파일을 읽을 수 없으면 앱이 시작되지 않는다.

비밀이 아닌 설정(JWT 만료 시간, 메일 호스트·포트, 카카오 provider 주소, OAuth scope 등)은 `application.yml`에 커밋돼 있다.

### 서버 전용

| 변수 | 비밀 | 필수 여부 | 기본값 | 설명 |
| --- | --- | --- | --- | --- |
| `APP_DOMAIN` | 아니오 | 서버 필수 | 없음 | Caddy가 인증서를 받고 요청을 받는 도메인(예: `showmoa-dev.duckdns.org`). 서버 환경 파일에 둔다. 로컬 `.env`에는 필요 없다 |
| `HEALTH_AUTH_USER` | 아니오 | 서버 필수 | 없음 | 외부에서 상태 확인(`/actuator/health`)을 볼 감시 전용 계정 이름. Caddy가 Basic 인증에 쓴다. 없으면 Compose가 실행을 멈춘다 |
| `GRAFANA_CLOUD_PROM_URL` | 아니오 | 서버 필수 | 없음 | 지표를 보낼 Grafana Cloud Prometheus 주소(Remote Write, `https://prometheus-...grafana.net/api/prom/push`). 수집 프로그램(Alloy)이 쓴다. 없으면 Compose가 실행을 멈춘다 |
| `GRAFANA_CLOUD_PROM_USER` | 아니오 | 서버 필수 | 없음 | Grafana Cloud Prometheus 사용자 번호(숫자) |
| `GRAFANA_CLOUD_PROM_TOKEN` | 예 | 서버 필수 | 없음 | Grafana Cloud 접근 토큰(지표 쓰기 `metrics:write`만 준다) |
| `HEALTHCHECK_BACKUP_URL` | 예 | 선택 | 없음 | 백업 결과 신호 주소(Healthchecks.io의 ping URL). 비어 있으면 신호를 보내지 않는다. 주소를 아는 사람은 누구나 신호를 보낼 수 있어 비밀로 다룬다 |
| `HEALTHCHECK_SYNC_URL` | 예 | 선택 | 없음 | 동기화 결과 신호 주소. `deploy/sync-check.sh`가 쓴다 |
| `HEALTH_AUTH_HASH` | 예 | 서버 필수 | 없음 | 감시 계정 비밀번호의 bcrypt 해시. **이 값만 작은따옴표로 감싼다**(아래 작성 규칙의 예외). 원문 비밀번호는 감시 서비스와 팀 비밀번호 관리 도구에만 두고 서버에는 해시만 둔다. 만드는 법은 가이드의 '감시 계정' |
| `SWAGGER_AUTH_USER` | 아니오 | 서버 필수 | 없음 | 외부에서 API 문서(Swagger UI, `/v3/api-docs`)를 볼 문서 전용 계정 이름. 팀원이 함께 쓴다. Caddy가 Basic 인증에 쓴다. 없으면 Compose가 실행을 멈춘다 |
| `SWAGGER_AUTH_HASH` | 예 | 서버 필수 | 없음 | 문서 계정 비밀번호의 bcrypt 해시. `HEALTH_AUTH_HASH`처럼 **작은따옴표로 감싼다**. 원문 비밀번호는 팀 비밀번호 관리 도구에만 둔다. 만드는 법은 가이드의 'API 문서 계정' |

아래 값은 서버 구성(컨테이너 이름·네트워크)에 따라 정해지므로 `docker-compose.server.yml`에 커밋돼 있고, 환경 파일에 같은 이름이 있어도 이 값이 우선한다. 서버 환경 파일에는 넣지 않는다.

| 변수 | 값 | 설명 |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `dev` | 활성 프로필 |
| `DB_HOST`, `DB_PORT` | `postgres`, `5432` | 같은 Compose 네트워크의 DB 컨테이너 |
| `REDIS_HOST`, `REDIS_PORT` | `redis`, `6379` | 같은 Compose 네트워크의 Valkey 컨테이너 |
| `TZ` | `Asia/Seoul` | 컨테이너 기본 시간대는 UTC다. `createdAt` 등이 JVM 기본 시간대를 따른다 |
| `TRUSTED_PROXY_CIDR` | `172.30.0.10/32` | 앱이 `X-Forwarded-For`·`X-Forwarded-Proto`를 믿는 프록시(Caddy의 고정 IP). 값에 `/`가 있으면 CIDR, 없으면 정규식으로 해석된다(Tomcat 11). 지정하지 않으면 기본값 `^$`로 어떤 프록시도 믿지 않아, 앱이 자기 주소를 `http://`로 알고 모든 요청을 Caddy IP에서 온 것으로 본다. **빈 문자열은 쓰지 않는다**(버전에 따라 "모두 신뢰"로 해석될 수 있다) |

`DB_PORT`·`REDIS_PORT`는 서버 환경 파일에도 둔다. 기본 Compose 파일이 호스트 쪽 공개 포트(`127.0.0.1:<포트>`)를 정할 때 이 값을 쓴다. 앱은 override 값(`5432`, `6379`)으로 컨테이너에 직접 붙는다.

## 활성 프로필

공통 설정에는 기본 프로필이 없다. 지정하지 않으면 `default` 프로필로 뜨고, local 전용 설정(`ddl-auto: update`, 위 표의 local 기본값)은 적용되지 않는다.

| 실행 방식 | 프로필 지정 |
| --- | --- |
| `./gradlew bootRun` | `local`이 자동 지정된다. 다른 프로필은 `--args='--spring.profiles.active=local,kopis-import'`처럼 넘긴다 |
| VS Code | `.vscode/settings.json`의 `java.debug.settings.vmArgs`(`-Dspring.profiles.active=local`)로 자동 지정 |
| IntelliJ | 실행 구성의 Active profiles에 `local`을 지정한다 |
| 테스트 | `build.gradle`의 `test` 태스크가 `local,test`를 지정한다. DB에 붙는 테스트 클래스에는 IDE 실행을 위해 `@ActiveProfiles({"local", "test"})`를 붙인다([테스트 DB 가이드](../test-db-guide.md)) |
| 서버 | `docker-compose.server.yml`의 `SPRING_PROFILES_ACTIVE`(컨테이너 OS 환경변수라 프로필이 켜진다) |

`.env`에 `SPRING_PROFILES_ACTIVE`를 적어도 프로필은 켜지지 않는다. 이 이름 변환은 OS 환경변수에만 적용된다.

## `.env` 작성 규칙

Spring(`.properties` 형식)과 Docker Compose가 같은 파일을 읽으므로 둘 다에서 같게 해석되는 형식만 쓴다. 서버 환경 파일도 같은 규칙을 따른다.

- `KEY=value` 한 줄 형식. `export` 접두어를 쓰지 않는다.
- 값을 따옴표로 감싸지 않는다(Spring은 따옴표를 값의 일부로 읽는다).
- 값에 `$`를 쓰지 않는다(Compose가 변수로 치환한다).
- 값에 공백과 `#`을 쓰지 않는다(Compose는 공백 뒤 `#`을 주석으로 본다). 비밀번호는 영문·숫자·`-`·`_`로 만든다.
- **예외(서버 환경 파일의 `HEALTH_AUTH_HASH`, `SWAGGER_AUTH_HASH` 둘):** bcrypt 해시는 `$`를 포함해 피할 수 없으므로 작은따옴표로 감싼다(`HEALTH_AUTH_HASH='$2a$14$...'`). Compose는 작은따옴표 안을 치환하지 않고 그대로 읽는다. 이 값은 Caddy만 쓰고 Spring은 쓰지 않는다. 격리 환경에서 Caddy 컨테이너 안의 값이 원본 해시와 같은 것을 확인했다.

## 트러블슈팅

| 증상 | 원인 |
| --- | --- |
| `Could not resolve placeholder 'DB_NAME'` 등 | `.env`가 없거나 변수가 빠짐. IDE 실행 구성의 작업 디렉터리가 프로젝트 루트가 아니어도 `.env`를 못 읽는다 |
| `Could not resolve placeholder 'APP_CORS_ALLOWED_ORIGINS'` | 로컬인데 `local` 프로필이 지정되지 않음(서버라면 변수 누락) |
| `WeakKeyException` | `JWT_SECRET`이 32바이트보다 짧음 |
| 값을 바꿨는데 반영되지 않음 | 셸이나 IDE에 같은 이름의 환경변수가 있음, 또는 `application-local.yml`에 같은 키가 남아 있음 |
| 서버에서 앱이 `password authentication failed`로 시작하지 않음 | Compose 변수 치환은 셸 환경변수를 `--env-file`보다 우선한다. 셸에 `DB_PASSWORD` 등이 있는 계정으로 `deploy/compose.sh`를 실행해 DB 볼륨을 처음 만들면, DB는 셸 값으로 초기화되고 앱은 환경 파일 값을 받아 어긋난다. `sudo deploy/compose.sh`로 실행한다(`sudo`가 환경변수를 초기화한다) |
| `password authentication failed` (로컬) | 다른 프로젝트용으로 `~/.zshrc` 등에 `export DB_PASSWORD=...`가 있으면 Compose와 Spring 모두 `.env` 대신 그 값을 쓴다. DB 볼륨도 그 값으로 초기화된다. `env \| grep -E '^(DB_\|REDIS_)'`로 확인 |
