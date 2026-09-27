# 로컬 개발 환경 설정 가이드

로컬에서는 **DB(PostGIS)와 캐시(Valkey)만 Docker Compose로** 띄우고, 앱은 IDE나 Gradle `bootRun`으로 실행합니다. 접속 정보와 비밀값은 프로젝트 루트의 `.env` 한 곳에 둡니다. Compose와 Spring Boot가 둘 다 이 파일을 읽습니다.

변수별 설명과 필수 여부는 [`configuration.md`](./configuration.md)를 참고하세요. 명령은 **Mac(터미널)**과 **Windows(PowerShell)**로 나눠 적었습니다. `docker` 명령은 두 OS에서 같습니다.

## 처음 한 번

### 1. Docker Desktop 설치

#### Mac: 설치

- [Docker Desktop](https://www.docker.com/products/docker-desktop)을 설치합니다.
- **Apple Silicon(M 시리즈):** Docker Desktop → Settings → General에서 **Apple Virtualization framework**와 **Use Rosetta for x86_64/amd64 emulation**을 켭니다. PostGIS 이미지(`postgis/postgis:18-3.6`)가 amd64만 제공해서 에뮬레이션으로 실행됩니다. Intel Mac은 설정할 것이 없습니다.

#### Windows: 설치

1. 관리자 PowerShell에서 WSL2를 설치하고 재부팅합니다(이미 있으면 건너뜀).

   ```powershell
   wsl --install
   ```

2. [Docker Desktop](https://www.docker.com/products/docker-desktop)을 설치합니다. Settings → General에서 **Use the WSL 2 based engine**이 켜져 있는지 확인합니다.

### 2. `.env` 만들기

프로젝트 루트에서 실행합니다.

```bash
cp .env.example .env                 # Mac
```

```powershell
Copy-Item .env.example .env          # Windows
```

- 그대로 두면 앱이 뜹니다. DB 계정, Valkey 비밀번호, 로컬 JWT 비밀키는 팀 공용 로컬 값이 들어 있습니다.
- 기능별로 필요한 값만 팀 Notion·단톡방에서 받아 채웁니다.

| 쓰려는 기능 | 채울 값 |
| --- | --- |
| 구글·카카오 소셜 로그인 | `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `KAKAO_CLIENT_ID`, `KAKAO_CLIENT_SECRET` |
| 이메일 인증·비밀번호 찾기 | `MAIL_PASSWORD` (팀 공용 발송 계정의 앱 비밀번호) |
| KOPIS 데이터 적재 | `KOPIS_API_KEY` ([KOPIS 적재 가이드](../kopis-import-guide.md)) |
| 지도 검색 | `NAVER_MAP_CLIENT_ID`, `NAVER_MAP_CLIENT_SECRET` ([네이버 지도 가이드](../naver-map-guide.md)) |

`.env` 작성 규칙: `KEY=value` 한 줄 형식, `export` 금지, 값에 따옴표·`$` 금지. Windows에서 줄바꿈이 CRLF여도 Compose와 Spring 모두 정상적으로 읽습니다.

### 3. 5432·6379 포트 비우기

직접 설치한 Postgres나 Redis가 같은 포트를 쓰고 있으면 Compose가 뜨지 않습니다.

#### Mac: 포트 비우기 (Homebrew로 설치한 경우)

```bash
brew services list
brew services stop postgresql@<버전>
brew services stop redis
```

#### Windows: 포트 비우기

```powershell
netstat -ano | findstr ":5432 :6379"          # 사용 중인지 확인
Get-Service *postgres*                         # 설치된 Postgres 서비스 이름 확인
# 아래 두 줄은 관리자 PowerShell에서 실행
Stop-Service -Name <서비스이름>
Set-Service -Name <서비스이름> -StartupType Manual   # 부팅 시 자동 시작 끄기
```

중지하기 어렵다면 `.env`의 `DB_PORT`, `REDIS_PORT`를 다른 값으로 바꿉니다. Compose와 앱이 같은 값을 쓰므로 다른 곳은 고치지 않아도 됩니다.

## 실행

```bash
docker compose up -d          # DB·캐시 실행
docker compose ps             # 두 서비스 모두 (healthy)인지 확인
```

앱 실행 (`local` 프로필이 자동 적용):

```bash
./gradlew bootRun             # Mac
```

```powershell
.\gradlew.bat bootRun         # Windows
```

- **IDE로 실행할 때** (공통 설정에는 기본 프로필이 없습니다)
  - **VS Code:** 저장소의 `.vscode/settings.json`이 Java 실행에 `-Dspring.profiles.active=local`을 자동으로 넘깁니다. `FindTheatreApplication`의 Run 버튼으로 바로 실행하면 됩니다.
  - **IntelliJ:** 실행 구성의 **Active profiles에 `local`**을 지정하고, 작업 디렉터리를 프로젝트 루트로 둡니다.
  - 제대로 떴다면 시작 로그 앞부분에 `The following 1 profile is active: "local"`이 보입니다.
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
2. `.env`를 만든 뒤(위 "2. `.env` 만들기"), 기존 파일에 있던 KOPIS 키·메일 비밀번호 등을 `.env`의 해당 변수로 옮깁니다.
3. `application-local.yml`에서 아래 항목을 **삭제**합니다. 남아 있으면 `.env`보다 우선 적용돼 값이 바뀌지 않습니다.
   - `spring.datasource`, `spring.data.redis`, `spring.mail`, `spring.jpa.hibernate.ddl-auto`
   - `spring.security.oauth2`, `kopis`, `jwt`, `naver-map`, `app`
   - 로그 레벨 같은 개인 설정만 남깁니다. 남길 게 없으면 파일을 지워도 됩니다.
4. Valkey에 비밀번호가 생겼으므로 컨테이너를 다시 만듭니다: `docker compose up -d`. Valkey에는 캐시와 refresh token만 있어 데이터 손실은 없고, 다시 로그인하면 됩니다.
5. IntelliJ를 쓴다면 실행 구성에 Active profiles `local`을 지정합니다. VS Code는 저장소 설정으로 자동 지정됩니다.

기존 Docker DB 볼륨은 `.env.example`의 계정(`findtheatre`)과 같은 값으로 만들어져 있으므로 데이터는 그대로 이어집니다.

### 직접 설치한 Postgres를 쓰던 경우

예전 가이드대로 Postgres를 직접 설치해 썼다면(DB 이름이 `show_moa` 등으로 다를 수 있음), 필요한 데이터만 Docker DB로 옮긴 뒤 직접 설치한 Postgres를 중지합니다. 아래 명령은 Mac·Windows 모두 같습니다(Windows는 Postgres 설치 폴더의 `bin`에 `pg_dump`가 있습니다).

```bash
# 1) 직접 설치한 Postgres가 켜져 있을 때 데이터만 내보내기
pg_dump -h localhost -p 5432 -U <계정> -d <DB명> --data-only -f local-data.sql

# 2) 직접 설치한 Postgres 중지 (위 "3. 포트 비우기") → Docker DB 실행
docker compose up -d

# 3) 앱을 한 번 실행해 테이블을 만든 뒤 종료하고, 데이터 넣기
docker compose cp local-data.sql postgres:/tmp/local-data.sql
docker compose exec postgres psql -v ON_ERROR_STOP=1 --single-transaction -U findtheatre -d findtheatre -f /tmp/local-data.sql
```

3번에서 오류가 나면 전체가 롤백되어 아무 데이터도 들어가지 않습니다. 오류 메시지(보통 테이블 구조 차이)를 확인한 뒤 다시 실행하세요.

## 테스트

```bash
./gradlew test                # Mac
```

```powershell
.\gradlew.bat test            # Windows
```

`FindTheatreApplicationTests`는 전체 애플리케이션을 띄우므로 `.env`와 실행 중인 DB·Valkey(`docker compose up -d`)가 필요합니다.

테스트는 개발 DB가 아니라 같은 Postgres 안의 테스트 전용 DB를 씁니다. 처음 한 번 준비가 필요합니다: [테스트 DB 가이드](../test-db-guide.md)

## 문제 해결

| 증상 | 원인 / 해결 |
| --- | --- |
| `docker compose up` 시 `required variable DB_NAME is missing a value` | `.env`가 없음. 위 "2. `.env` 만들기" |
| `password authentication failed for user "findtheatre"` | 셸이나 OS에 같은 이름의 환경변수(`DB_PASSWORD` 등)가 있으면 `.env`보다 우선합니다. 아래 명령으로 확인하고, 다른 프로젝트용이라면 이름을 바꾸거나 지우세요. 이미 그 값으로 DB 볼륨이 만들어졌다면 볼륨을 다시 만들어야 합니다(데이터 삭제 주의). |
| `Could not resolve placeholder 'DB_NAME'` 등 | 앱이 `.env`를 못 읽음. `.env`가 프로젝트 루트에 있는지, IDE 작업 디렉터리가 루트인지 확인 |
| `Could not resolve placeholder 'APP_CORS_ALLOWED_ORIGINS'` | `local` 프로필 없이 실행됨. IntelliJ는 Active profiles에 `local` 지정. VS Code는 `.vscode/settings.json`의 `java.debug.settings.vmArgs`가 남아 있는지, 개인 `launch.json`이 이를 덮어쓰지 않는지 확인 |
| `NOAUTH Authentication required` | Valkey 컨테이너가 다른 비밀번호로 만들어짐. `docker compose up -d --force-recreate redis` |
| `WeakKeyException` | `JWT_SECRET`이 32바이트보다 짧음 |
| `.env`를 바꿨는데 반영 안 됨 | `application-local.yml`에 같은 설정이 남아 있음(위 "옮기기" 3번), 또는 셸·IDE에 같은 환경변수가 있음 |
| `Bind for 127.0.0.1:5432 failed: port is already allocated` | 다른 Postgres가 5432 사용 중. 위 "3. 포트 비우기" 참고 |
| `Web server failed to start. Port 8080 was already in use` | 다른 프로세스가 8080 사용 중. 기존 서버 종료 후 재시도 |
| (Windows) `docker` 명령이 없다고 나옴 | Docker Desktop이 실행 중인지 확인. 설치 직후라면 PowerShell을 새로 엽니다 |

같은 이름의 환경변수가 있는지 확인하는 명령:

```bash
env | grep -E '^(DB_|REDIS_)'                                        # Mac (~/.zshrc 등에 export가 있는지도 확인)
```

```powershell
Get-ChildItem Env: | Where-Object Name -match '^(DB_|REDIS_)'        # Windows (시스템 속성 → 환경 변수에서도 확인)
```

## 참고

- 비밀값은 이 문서, 코드, PR 어디에도 실제 값을 적지 않습니다. 팀 Notion 또는 단톡방에서 확인하세요.
- 새 설정 항목이 추가되면 `.env.example`과 [`configuration.md`](./configuration.md)를 함께 수정해주세요.
