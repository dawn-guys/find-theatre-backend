# 로컬 개발 환경 설정 가이드

로컬에서는 **DB(PostGIS)와 캐시(Valkey)만 Docker Compose로** 띄우고, 앱은 IDE나 `./gradlew bootRun`으로 실행합니다. 접속 정보와 비밀값은 프로젝트 루트의 `.env` 한 곳에 둡니다. Compose와 Spring Boot가 둘 다 이 파일을 읽습니다.

변수별 설명과 필수 여부는 [`configuration.md`](./configuration.md)를 참고하세요.

## 처음 한 번

### 1. Docker Desktop 설치

- **Apple Silicon Mac:** Docker Desktop → Settings → General에서 **Apple Virtualization framework**와 **Use Rosetta for x86_64/amd64 emulation**을 켭니다. PostGIS 이미지(`postgis/postgis:18-3.6`)가 amd64만 제공해서 에뮬레이션으로 실행됩니다.

### 2. `.env` 만들기

```bash
cp .env.example .env
```

- 그대로 두면 앱이 뜹니다. DB 계정, Valkey 비밀번호, 로컬 JWT 비밀키는 팀 공용 로컬 값이 들어 있습니다.
- 기능별로 필요한 값만 팀 Notion·단톡방에서 받아 채웁니다.

| 쓰려는 기능 | 채울 값 |
| --- | --- |
| 구글·카카오 소셜 로그인 | `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `KAKAO_CLIENT_ID`, `KAKAO_CLIENT_SECRET` |
| 이메일 인증·비밀번호 찾기 | `MAIL_PASSWORD` (팀 공용 발송 계정의 앱 비밀번호) |
| KOPIS 데이터 적재 | `KOPIS_API_KEY` ([KOPIS 적재 가이드](../kopis-import-guide.md)) |
| 지도 검색 | `NAVER_MAP_CLIENT_ID`, `NAVER_MAP_CLIENT_SECRET` ([네이버 지도 가이드](../naver-map-guide.md)) |

`.env` 작성 규칙: `KEY=value` 한 줄 형식, `export` 금지, 값에 따옴표·`$` 금지.

### 3. 5432·6379 포트 비우기

직접 설치한 Postgres나 Redis가 같은 포트를 쓰고 있으면 Compose가 뜨지 않습니다.

```bash
brew services list
brew services stop postgresql@<버전>
brew services stop redis
```

중지하기 어렵다면 `.env`의 `DB_PORT`, `REDIS_PORT`를 다른 값으로 바꿉니다. Compose와 앱이 같은 값을 쓰므로 다른 곳은 고치지 않아도 됩니다.

## 실행

```bash
docker compose up -d          # DB·캐시 실행
docker compose ps             # 두 서비스 모두 (healthy)인지 확인
./gradlew bootRun             # 앱 실행 (local 프로필이 자동 적용)
```

- **IDE로 실행할 때**는 실행 구성의 **Active profiles에 `local`**을 지정하고, 작업 디렉터리를 프로젝트 루트로 둡니다. 공통 설정에는 기본 프로필이 없습니다.
- 로컬 DB 스키마는 local 프로필의 `ddl-auto: update`가 엔티티 기준으로 자동으로 만듭니다.
- 확인: <http://localhost:8080/swagger-ui.html>

### 동작 확인 명령

```bash
docker compose exec postgres psql -U findtheatre -d findtheatre -c "SELECT postgis_full_version();"
docker compose exec redis valkey-cli ping   # PONG (비밀번호는 컨테이너 환경변수로 자동 전달)
```

### 종료

```bash
docker compose stop      # 컨테이너 중지 (데이터 유지)
docker compose down      # 컨테이너 삭제 (데이터 유지)
```

> ⚠️ `docker compose down -v`는 **DB 데이터(pgdata 볼륨)까지 삭제**합니다. 데이터를 지우려는 게 아니라면 쓰지 마세요.

## 기존 방식(`application-local.yml`)에서 옮기기

이전에는 접속 정보와 비밀값을 `src/main/resources/application-local.yml`에 직접 넣었습니다. 한 번만 아래를 진행하세요.

1. 기존 `application-local.yml`을 백업합니다(전환이 끝날 때까지 보관).
2. `cp .env.example .env` 후, 기존 파일에 있던 KOPIS 키·메일 비밀번호 등을 `.env`의 해당 변수로 옮깁니다.
3. `application-local.yml`에서 아래 항목을 **삭제**합니다. 남아 있으면 `.env`보다 우선 적용돼 값이 바뀌지 않습니다.
   - `spring.datasource`, `spring.data.redis`, `spring.mail`, `spring.jpa.hibernate.ddl-auto`
   - `spring.security.oauth2`, `kopis`, `jwt`, `naver-map`, `app`
   - 로그 레벨 같은 개인 설정만 남깁니다. 남길 게 없으면 파일을 지워도 됩니다.
4. Valkey에 비밀번호가 생겼으므로 컨테이너를 다시 만듭니다: `docker compose up -d`. Valkey에는 캐시와 refresh token만 있어 데이터 손실은 없고, 다시 로그인하면 됩니다.
5. IDE 실행 구성에 Active profiles `local`을 지정합니다.

기존 DB 볼륨은 `.env.example`의 계정(`findtheatre`)과 같은 값으로 만들어져 있으므로 데이터는 그대로 이어집니다.

**직접 설치한 Postgres를 쓰던 경우:** 필요한 데이터가 있으면 옮긴 뒤 로컬 Postgres를 중지합니다.

```bash
pg_dump -h localhost -p 5432 -U <계정> -d <DB명> --data-only > local-data.sql   # 로컬 Postgres가 켜져 있을 때
brew services stop postgresql@<버전>
docker compose up -d
docker compose exec -T postgres psql -U findtheatre -d findtheatre < local-data.sql  # 앱을 한 번 띄워 테이블을 만든 뒤
```

## 테스트

`./gradlew test`의 `FindTheatreApplicationTests`는 전체 애플리케이션을 띄우므로 `.env`와 실행 중인 DB·Valkey(`docker compose up -d`)가 필요합니다.

## 문제 해결

| 증상 | 원인 / 해결 |
| --- | --- |
| `docker compose up` 시 `required variable DB_NAME is missing a value` | `.env`가 없음. `cp .env.example .env` |
| `password authentication failed for user "findtheatre"` | 셸에 같은 이름의 변수(`DB_PASSWORD` 등)가 `export`돼 있으면 `.env`보다 우선합니다. `env \| grep -E '^(DB_\|REDIS_)'`로 확인하고, 다른 프로젝트용이라면 `~/.zshrc` 등에서 이름을 바꾸거나 해당 셸에서 `unset` 하세요. 이미 그 값으로 DB 볼륨이 만들어졌다면 볼륨을 다시 만들어야 합니다(데이터 삭제 주의). |
| `Could not resolve placeholder 'DB_NAME'` 등 | 앱이 `.env`를 못 읽음. `.env`가 프로젝트 루트에 있는지, IDE 작업 디렉터리가 루트인지 확인 |
| `Could not resolve placeholder 'APP_CORS_ALLOWED_ORIGINS'` | `local` 프로필 없이 실행됨. IDE Active profiles에 `local` 지정 |
| `NOAUTH Authentication required` | Valkey 컨테이너가 다른 비밀번호로 만들어짐. `docker compose up -d --force-recreate redis` |
| `WeakKeyException` | `JWT_SECRET`이 32바이트보다 짧음 |
| `.env`를 바꿨는데 반영 안 됨 | `application-local.yml`에 같은 설정이 남아 있음(위 "옮기기" 3번), 또는 셸·IDE에 같은 환경변수가 있음 |
| `Bind for 127.0.0.1:5432 failed: port is already allocated` | 다른 Postgres가 5432 사용 중. 위 "포트 비우기" 참고 |
| `Web server failed to start. Port 8080 was already in use` | 다른 프로세스가 8080 사용 중. 기존 서버 종료 후 재시도 |

## 참고

- 비밀값은 이 문서, 코드, PR 어디에도 실제 값을 적지 않습니다. 팀 Notion 또는 단톡방에서 확인하세요.
- 새 설정 항목이 추가되면 `.env.example`과 [`configuration.md`](./configuration.md)를 함께 수정해주세요.
