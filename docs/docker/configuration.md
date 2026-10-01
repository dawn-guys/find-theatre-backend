# 환경변수와 프로필

로컬·개발 서버·운영 서버는 같은 `application.yml`을 쓰고, 환경마다 **환경변수 값과 활성 프로필만** 다르다. 이 문서가 변수 목록의 기준이며, `.env.example`과 서버 환경 파일은 이 목록을 따른다.

## 값이 들어오는 경로

| 환경 | 값을 두는 곳 | 비고 |
| --- | --- | --- |
| 로컬 | 프로젝트 루트 `.env` | `application.yml`이 `optional:file:.env[.properties]`로 읽는다. Git에서 제외됨 |
| 개발·운영 서버 | 서버 환경 파일(예: `/etc/findtheatre/app.env`) | systemd `EnvironmentFile`로 OS 환경변수로 주입. 서버 Compose도 `--env-file`로 같은 파일을 읽는다(04) |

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
| `HOLIDAY_API_KEY` | 예 | 기능 사용 시 | 빈 값 | 공휴일 조회(공공데이터포털 한국천문연구원 특일 정보). 일반 인증키 중 **Decoding** 키를 넣는다(Encoding 키는 두 번 인코딩된다). 없으면 `GET /api/holidays`가 503을 돌려준다 |

비밀이 아닌 설정(JWT 만료 시간, 메일 호스트·포트, 카카오 provider 주소, OAuth scope 등)은 `application.yml`에 커밋돼 있다.

## 활성 프로필

공통 설정에는 기본 프로필이 없다. 지정하지 않으면 `default` 프로필로 뜨고, local 전용 설정(`ddl-auto: update`, 위 표의 local 기본값)은 적용되지 않는다.

| 실행 방식 | 프로필 지정 |
| --- | --- |
| `./gradlew bootRun` | `local`이 자동 지정된다. 다른 프로필은 `--args='--spring.profiles.active=local,kopis-import'`처럼 넘긴다 |
| VS Code | `.vscode/settings.json`의 `java.debug.settings.vmArgs`(`-Dspring.profiles.active=local`)로 자동 지정 |
| IntelliJ | 실행 구성의 Active profiles에 `local`을 지정한다 |
| 테스트 | `build.gradle`의 `test` 태스크가 `local,test`를 지정한다. DB에 붙는 테스트 클래스에는 IDE 실행을 위해 `@ActiveProfiles({"local", "test"})`를 붙인다([테스트 DB 가이드](../test-db-guide.md)) |
| 서버 jar | systemd `ExecStart`에 `--spring.profiles.active=dev` 또는 `prod` |

`.env`에 `SPRING_PROFILES_ACTIVE`를 적어도 프로필은 켜지지 않는다. 이 이름 변환은 OS 환경변수에만 적용된다.

## `.env` 작성 규칙

Spring(`.properties` 형식), Docker Compose, systemd가 같은 파일 형식을 읽으므로 모두에서 같게 해석되는 형식만 쓴다. 서버 환경 파일도 같은 규칙을 따른다.

- `KEY=value` 한 줄 형식. `export` 접두어를 쓰지 않는다.
- 값을 따옴표로 감싸지 않는다(Spring은 따옴표를 값의 일부로 읽는다).
- 값에 `$`를 쓰지 않는다(Compose가 변수로 치환한다).
- 값에 공백과 `#`을 쓰지 않는다(Compose는 공백 뒤 `#`을 주석으로 본다). 비밀번호는 영문·숫자·`-`·`_`로 만든다.

## 트러블슈팅

| 증상 | 원인 |
| --- | --- |
| `Could not resolve placeholder 'DB_NAME'` 등 | `.env`가 없거나 변수가 빠짐. IDE 실행 구성의 작업 디렉터리가 프로젝트 루트가 아니어도 `.env`를 못 읽는다 |
| `Could not resolve placeholder 'APP_CORS_ALLOWED_ORIGINS'` | 로컬인데 `local` 프로필이 지정되지 않음(서버라면 변수 누락) |
| `WeakKeyException` | `JWT_SECRET`이 32바이트보다 짧음 |
| 값을 바꿨는데 반영되지 않음 | 셸이나 IDE에 같은 이름의 환경변수가 있음, 또는 `application-local.yml`에 같은 키가 남아 있음 |
| `password authentication failed` (로컬) | 다른 프로젝트용으로 `~/.zshrc` 등에 `export DB_PASSWORD=...`가 있으면 Compose와 Spring 모두 `.env` 대신 그 값을 쓴다. DB 볼륨도 그 값으로 초기화된다. `env \| grep -E '^(DB_\|REDIS_)'`로 확인 |
