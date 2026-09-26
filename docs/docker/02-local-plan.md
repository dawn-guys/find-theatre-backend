# 02. 로컬 Docker 구성과 팀 전환

## 목표

팀원 로컬의 PostGIS·Valkey를 저장소의 Compose 하나로 통일하고, 01에서 정한 환경변수로 앱을 실행하게 한다. Docker로 실행하는 대상은 DB와 캐시뿐이며, 앱은 IDE 또는 `./gradlew bootRun`으로 실행한다.

이 Compose 파일은 서버(04·05)에서도 기본 파일로 쓴다. 그래서 **포트 바인딩과 Valkey 비밀번호는 로컬에서부터 서버와 같은 방식**으로 둔다.

실행 순서: `.env` 준비 → `docker compose up -d` → IDE(`local` 프로필) 또는 `./gradlew bootRun`. 로컬 스키마는 local 프로필의 `ddl-auto: update`가 만든다.

**변경 파일:** `docker-compose.yml`, 루트 `.env.example`, `.gitignore`, `README.md`, `docs/local-setup-guide.md` → `docs/docker/local-setup-guide.md`, `docs/kopis-import-guide.md`, 필요하면 `docs/naver-map-guide.md`.

## 1. Compose 정리

1. 접속 정보를 `.env`에서 읽도록 바꾸되, 다음은 현재 값을 유지한다.
   - 캐시 서비스 이름 `redis`(이미지가 Valkey여도 이름은 바꾸지 않는다)
   - `container_name`(`findtheatre-postgres`, `findtheatre-redis`). `docs/sql`이 `docker exec findtheatre-postgres`를 사용한다.
   - 이미지 태그와 `pgdata` 볼륨
2. Postgres 서비스에 `platform: linux/amd64`를 명시한다(팀 합의 사항). 이미지가 amd64만 제공하므로, 명시하지 않으면 Apple Silicon에서 이미지를 받지 못하거나 경고가 난다.
3. Postgres 컨테이너 환경값은 01의 변수로 채운다: `POSTGRES_DB: ${DB_NAME:?...}`, `POSTGRES_USER: ${DB_USERNAME:?...}`, `POSTGRES_PASSWORD: ${DB_PASSWORD:?...}`.
4. **포트는 `127.0.0.1`에만 바인딩한다:** `127.0.0.1:${DB_PORT:-5432}:5432`, `127.0.0.1:${REDIS_PORT:-6379}:6379`.
   - 로컬 앱은 `localhost`로 접속하므로 영향이 없고, 서버용 파일이 포트를 다시 정의할 필요가 없어진다.
   - Compose는 여러 파일의 `ports` 목록을 합친다. 기본 파일에 `5432:5432`(모든 인터페이스)를 두고 서버용 파일에 `127.0.0.1:5432:5432`를 추가하면 두 바인딩이 모두 남는다(`docker compose config`로 확인함). 기본 파일부터 로컬 바인딩으로 두어 이 문제를 없앤다.
   - 기본 포트는 Spring의 기본값(01)과 같다.
5. **Valkey 비밀번호를 켠다.** `command: ["valkey-server", "--requirepass", "${REDIS_PASSWORD:?...}"]`로 실행한다. 로컬과 서버가 같은 설정·같은 healthcheck·같은 Spring 설정을 쓰게 하기 위해서다. 명령줄 인자는 `docker inspect`로 볼 수 있지만, Docker 접근 권한이 있으면 이미 컨테이너 전체에 접근할 수 있으므로 허용한다.
6. healthcheck를 추가한다. Compose 안에서 컨테이너 환경변수는 `$$`로 이스케이프한다.
   - Postgres: `pg_isready -U $${POSTGRES_USER} -d $${POSTGRES_DB}`
   - Valkey: 컨테이너에 `REDISCLI_AUTH: ${REDIS_PASSWORD}`를 환경변수로 넘기고 `valkey-cli ping | grep -q PONG`을 실행한다. 파이프를 쓰므로 healthcheck는 `CMD-SHELL` 형식으로 적는다. 비밀번호가 명령줄에 드러나지 않는다.
   - `valkey/valkey:8.1.9`에서 확인한 사실(2026-09): `valkey-cli`는 `REDISCLI_AUTH`를 읽는다(`VALKEYCLI_AUTH`는 읽지 않는다). 또 인증에 실패해 `NOAUTH`를 받아도 **종료 코드가 0**이므로, `valkey-cli ping`만으로는 인증 실패가 healthy로 보인다. 반드시 출력의 `PONG`을 검사한다.
7. 서버에만 필요한 설정(재시작 정책 등)은 이 파일에 넣지 않는다. 04에서 서버용 override 파일로 분리한다.
8. `.gitignore` 끝에 중복으로 들어간 `application-local.yml`(줄바꿈 없음)을 정리하고, `.env.example`이 무시되지 않는지 확인한다.

## 2. `.env.example`

1. 01의 변수 목록을 모두 담고, 상단 주석에 작성 규칙(`export`·따옴표·`$` 금지)을 적는다.
2. `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` 예시값은 **현재 Compose에 하드코딩된 값과 같게** 둔다. 기존 `pgdata` 볼륨이 그 값으로 초기화돼 있어서, 같아야 볼륨 마이그레이션 없이 전환된다. 로컬 전용 값임을 주석으로 표시한다.
3. `REDIS_PASSWORD`에는 로컬 전용 예시값을 둔다. 서버 값과 다르다는 점을 주석으로 표시한다.
4. `JWT_SECRET`은 32바이트 이상이어야 한다(`Keys.hmacShaKeyFor`, 짧으면 시작 시 `WeakKeyException`). 생성 명령 `openssl rand -base64 32`를 주석으로 안내한다.
5. 외부 API·OAuth·메일 키는 자리표시자로 두고, 값을 받는 곳(팀 Notion 등)을 적는다.

## 3. 가이드와 팀 전환

1. `docs/local-setup-guide.md`를 `docs/docker/local-setup-guide.md`로 옮기고, README 등 링크를 갱신한다.
2. 모든 로컬 가이드에서 직접 설치한 Postgres/Redis 경로를 없애고 Compose로 통일한다. README의 없는 파일(`application-local.yml.example`) 복사 명령은 `.env.example` 절차로 바꾼다.
3. `docker compose down -v`가 나오는 모든 곳(README 61~62행 등)에 데이터 삭제 경고를 붙인다.
4. **Apple Silicon:** `postgis/postgis:18-3.6`은 `linux/amd64`만 제공한다(2026-09 확인). Docker Desktop에서 Apple Virtualization framework와 Rosetta 옵션을 켜도록 안내한다.
5. **프로필 지정:** 공통 기본값이 없어지므로 `./gradlew bootRun`은 그대로 `local`로 뜨지만, IDE 실행 구성에는 Active profiles `local`을 지정해야 한다(01의 4번).
6. **직접 설치한 Postgres를 쓰던 팀원:** 필요한 데이터는 `pg_dump`로 옮기고, 5432를 점유하는 로컬 Postgres를 중지하거나(`brew services stop postgresql@<버전>`) `.env`의 `DB_PORT`를 바꾼다.
7. **기존 팀원 전환:**
   - `.env`를 만들고, `application-local.yml`에서 `.env`로 옮긴 항목을 제거한다. 전환이 끝날 때까지 기존 `application-local.yml`을 백업해 둔다.
   - Valkey에 비밀번호가 생기므로 `docker compose up -d`로 컨테이너를 다시 만든다. Valkey에는 캐시와 refresh token만 있어 데이터 영향은 없고, 다시 로그인하면 된다. 아직 Valkey를 쓰지 않던 팀원은 이 단계에서 처음 띄우면 된다.
8. **트러블슈팅:**
   - `Could not resolve placeholder ...`: 루트 `.env` 누락, 또는 IDE 실행 구성의 작업 디렉터리가 프로젝트 루트가 아님
   - `NOAUTH Authentication required`: `.env`의 `REDIS_PASSWORD`와 컨테이너 생성 시점의 값이 다름. 컨테이너를 다시 만든다.
   - 셸에 같은 이름의 변수가 있으면 Compose와 Spring 모두 `.env`보다 셸 값을 쓴다.
9. **테스트 전제:** `FindTheatreApplicationTests`는 `@SpringBootTest`로 전체 context를 올리므로 `.env`와 실행 중인 DB·Valkey가 필요하다. `AuthServiceTest`는 단위 테스트라 필요 없다.

## 병합과 롤백

- Compose의 필수값(`:?`) 처리가 병합되면 `.env`가 없는 팀원은 pull 직후 `docker compose up`이 실패한다. 01(프로필 기본값 제거 포함)과 함께 병합하고, 병합 시점에 팀에 전환 안내를 공유한다.
- 되돌릴 때는 PR을 revert하고 백업한 `application-local.yml`을 복원한 뒤 Valkey 컨테이너를 다시 만든다. 볼륨과 계정 값은 바꾸지 않았으므로 DB 데이터는 영향이 없지만, 전환 중 `ddl-auto: update`로 바뀐 스키마는 되돌아가지 않는다.

## 진행 상황

**상태: 구현 완료, PR 전** (2026-09-25, 브랜치 `chore/docker-local-env`, 커밋 `5bf91c0` + IDE 실행 설정 후속 커밋 예정). 01과 함께 병합한다.

| 할 일 | 상태 | 비고 |
| --- | --- | --- |
| 1. Compose 정리 | 완료 | `platform`, `127.0.0.1` 바인딩, Valkey `requirepass`, healthcheck(`CMD-SHELL`, PONG 검사) |
| 2. `.env.example` | 완료 | 팀 공용 로컬 값(DB 계정, 로컬 JWT, 메일 발송 계정)은 채움. OAuth는 `change-me` 자리표시자(비어 있으면 앱이 안 뜸) |
| 3. 가이드와 팀 전환 | 완료 | `docs/docker/local-setup-guide.md`로 옮겨 다시 작성, README·KOPIS·네이버 지도 가이드 갱신 |
| 병합 시 팀 공지 | 대기 | 병합 시점에 `local-setup-guide.md`의 "기존 방식에서 옮기기"를 공유 |

- 검증 환경: 원격 Docker 엔진(linux/amd64)에서 새 볼륨으로 실행. 포트는 `DB_PORT`·`REDIS_PORT`를 기본값이 아닌 값으로 바꿔 확인했다.
- 검증 중 발견: 셸에 `export DB_PASSWORD=...`(다른 프로젝트용)가 있으면 Compose가 `.env` 대신 그 값으로 DB 볼륨을 초기화한다. 가이드·`configuration.md` 트러블슈팅에 반영했다.

## 확인 체크리스트

- [x] `.env` 작성 후 `docker compose config --quiet`가 오류 없이 끝난다. 전체 `config` 출력은 비밀번호가 노출되므로 공유하지 않는다.
- [x] 필수 변수가 셸과 `.env` 어디에도 없으면 `docker compose up -d`가 안내 메시지와 함께 실패한다. (`.env에 DB_NAME이 필요합니다 (cp .env.example .env)` 확인)
- [x] `docker compose ps`에서 `postgres`, `redis`가 모두 healthy이고, 포트가 `127.0.0.1`에만 바인딩돼 있다. (다른 기기에서 두 포트 접속 차단도 확인)
- [x] `docker compose exec postgres psql -U <사용자> -d <DB명> -c "SELECT postgis_full_version();"`가 PostGIS 버전을 출력한다. (3.6)
- [x] Valkey가 인증 없는 명령을 `NOAUTH`로 거부하고, 비밀번호를 넘긴 `valkey-cli ping`은 `PONG`을 출력한다.
- [x] Valkey 컨테이너의 `REDISCLI_AUTH`를 틀린 값으로 바꾸면 healthcheck가 unhealthy가 된다. (healthcheck 명령이 틀린 값에서 종료 코드 1을 반환함을 확인)
- [x] 이미지 태그, `pgdata` 볼륨, `container_name`이 유지됐다.
- [x] 기존 볼륨이 있는 환경에서 `.env.example`을 그대로 복사한 `.env`로 기존 데이터에 접속된다. (`main`의 변경 전 Compose로 볼륨을 만들고 데이터·PostGIS 값을 넣은 뒤, 새 Compose와 `.env.example` 값으로 같은 볼륨에 다시 붙어 TCP 비밀번호 로그인과 데이터 조회를 확인. 포트만 25432로 바꿔 실행)
- [x] 새 체크아웃에서 `.env.example` 복사 → 값 입력 → `docker compose up -d` → `./gradlew bootRun` 순서로 앱이 뜨고, `http://localhost:8080/v3/api-docs`가 동작한다. (`application-local.yml` 없는 복사본에서 확인. 빈 DB에 테이블 자동 생성, 로그인 시도 기록이 Valkey에 인증을 거쳐 저장됨. 실제 로그인 후 refresh token 저장은 계정이 없어 미확인)
- [x] `DB_PORT`를 바꿔도 Compose와 앱이 같은 포트를 쓴다.
- [x] DB·Valkey를 띄운 상태에서 `./gradlew test`가 통과한다. (5개 통과)
- [x] README·로컬 가이드·KOPIS 가이드의 실행 순서와 서비스 이름이 일치하고, 직접 설치 경로가 남아 있지 않다.
- [x] 변경 파일에 실제 비밀값이나 개인 `.env`가 없다. (`.env.example`의 값은 기존에 문서·Compose에 공개돼 있던 로컬 전용 값뿐)
- [x] IDE로 실행된다. (VS Code Run 버튼으로 `local` 프로필 확인. 01의 같은 항목 참고)
- [x] Windows에서 체크아웃될 때처럼 CRLF 줄바꿈인 `.env`를 Compose와 Spring이 정상적으로 읽는다. (CRLF `.env`로 Compose 값에 `\r`이 섞이지 않음, 앱의 DB 로그인·Valkey 인증 쓰기 성공 확인)
- [ ] Windows 팀원이 가이드의 Windows 절차(WSL2·Docker Desktop, PowerShell 명령)로 세팅할 수 있다. — Mac에서는 실행할 수 없어 미확인. Windows 팀원 2명 중 1명이 따라 해 보고 결과를 반영한다.
