# 01. 설정 구조와 환경변수 계약

## 목표

로컬·개발 서버·운영 서버가 **같은 설정 파일과 같은 환경변수 이름**으로 동작하게 한다. 환경마다 달라지는 것은 환경변수 값과 활성 프로필뿐이어야 한다. 이 계획은 로컬 Docker(02)와 서버 배포(04·05)의 전제다.

**변경 파일:** `src/main/resources/application.yml`, `src/main/resources/application-dev.yml`, `src/main/resources/application-prod.yml`(새로 작성해 커밋), `.gitignore`, `build.gradle`(`bootRun` 프로필), `src/test/java/.../FindTheatreApplicationTests.java`, `docs/docker/configuration.md`(신규).

## 할 일

1. **현재 설정 키를 대조한다.** `application.yml`, `application-dev.yml`, Git에서 제외된 `application-local.yml`·`application-prod.yml`의 키와 코드의 `@Value`·`@ConfigurationProperties`를 대조한다. 비밀값 자체는 옮기지 않는다.
2. **환경변수 목록을 확정한다.** 아래는 초안이며, 확정본은 `configuration.md`에 둔다.

   | 변수 | 비밀 | 로컬 기본값 | 비고 |
   | --- | --- | --- | --- |
   | `DB_HOST`, `DB_PORT` | 아니오 | `localhost`, `5432` | Compose 공개 포트와 같은 값 |
   | `DB_NAME`, `DB_USERNAME` | 아니오 | 기존 Compose 값 | Compose의 `POSTGRES_*`도 이 변수로 채운다 |
   | `DB_PASSWORD` | 예 | 없음(`.env` 필수) | |
   | `REDIS_HOST`, `REDIS_PORT` | 아니오 | `localhost`, `6379` | |
   | `REDIS_PASSWORD` | 예 | 없음(`.env` 필수) | 로컬 포함 모든 환경에서 Valkey 비밀번호를 켠다(02) |
   | `JWT_SECRET` | 예 | 없음 | 32바이트 이상. 환경마다 다른 값 |
   | `KOPIS_API_KEY` | 예 | 없음 | |
   | `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | 예 | 없음 | |
   | `KAKAO_CLIENT_ID`, `KAKAO_CLIENT_SECRET` | 예 | 없음 | |
   | `MAIL_USERNAME`, `MAIL_PASSWORD` | 예 | 없음 | 메일 호스트·포트는 커밋 |
   | `NAVER_MAP_CLIENT_ID`, `NAVER_MAP_CLIENT_SECRET` | 예 | 없음 | |
   | `APP_CORS_ALLOWED_ORIGINS` | 아니오 | `http://localhost:3000` | 프론트 주소 |
   | `APP_OAUTH2_REDIRECT_URI` | 아니오 | `http://localhost:3000/oauth/callback` | 팀 공유값. 프론트 라우트와 대조해 확정 |

   활성 프로필은 환경변수 목록에 넣지 않는다. 지정 방법은 4번을 따른다.

3. **공통 `application.yml`에 placeholder를 둔다.**
   - `spring.config.import: optional:file:.env[.properties]`로 로컬 `.env`를 읽는다. 서버에서는 파일이 없어도 되고, OS 환경변수가 우선한다.
   - DB·Valkey 주소는 `jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME}`처럼 **호스트도 변수**로 받는다. 서버에서도 같은 설정을 쓰므로 `localhost`를 하드코딩하지 않는다.
   - Valkey 비밀번호는 `spring.data.redis.password: ${REDIS_PASSWORD}`로 받는다. 기본값을 두지 않아 누락 시 시작 단계에서 실패하게 한다.
   - 비밀이 아닌 값은 커밋한다: JWT 만료값(`jwt.access-token-expiration`, `jwt.refresh-token-expiration`, 밀리초), 메일 호스트·포트·SMTP 옵션, 카카오 provider URI·인증 방식·grant type·redirect-uri 템플릿·client-name·scope, 구글 scope.
   - 카카오 `redirect-uri: "{baseUrl}/login/oauth2/code/{registrationId}"`는 `{`로 시작하므로 반드시 따옴표로 감싼다.
   - JWT 속성 이름은 코드가 읽는 `*-token-expiration`을 쓴다(`*-token-validity` 같은 다른 이름을 쓰면 값이 주입되지 않는다).
4. **프로필 기본값을 제거하고 실행 방식별로 지정한다.** 지금은 공통 설정에 `spring.profiles.active: local`이 있어, 서버에서 프로필 지정을 빠뜨리면 local 설정(`ddl-auto: update` 포함)으로 뜬다.
   - 공통 설정의 `spring.profiles.active`를 제거한다. 지정하지 않으면 Spring은 `default` 프로필로 뜨고 local 블록은 적용되지 않는다(`ddl-auto`는 공통값 `validate`).
   - **로컬 `bootRun`:** `build.gradle`의 `bootRun` 작업에서만 `spring.profiles.active=local`을 기본으로 넘긴다. jar 실행에는 영향이 없다.
   - **로컬 IDE:** VS Code는 공유 설정(`.vscode/settings.json`의 `java.debug.settings.vmArgs`)으로 자동 지정한다. IntelliJ는 실행 구성의 Active profiles에 `local`을 지정하는 방법을 가이드에 적는다.
   - **서버:** systemd `ExecStart`에 `--spring.profiles.active=<dev|prod>`를 직접 적는다(04). 환경 파일 값에 의존하지 않는다.
   - `.env`에 프로필을 적는 방식은 쓰지 않는다. Spring의 환경변수 이름 변환(`SPRING_PROFILES_ACTIVE` → `spring.profiles.active`)은 OS 환경변수에만 적용되고, properties로 가져온 `.env`에는 적용된다고 볼 수 없다.
   - **결정 항목:** 활성 프로필이 없으면 앱 시작을 실패시키는 검사 코드를 추가할지 정한다. 추가하지 않으면 서버 체크리스트의 시작 로그 확인(`The following 1 profile is active: "dev"`)으로 대신한다.
5. **테스트 프로필을 명시한다.** `FindTheatreApplicationTests`는 지금 공통 기본값 `local`에 기대어 전체 context를 올린다. 기본값이 사라지면 `default` 프로필로 떠서 실패하므로 `@ActiveProfiles("local")`을 붙인다.
6. **local 전용 설정을 커밋되는 블록으로 옮긴다.** `ddl-auto: update`, SQL 로그처럼 개발에만 쓰는 설정은 `application.yml`의 `spring.config.activate.on-profile: local` 블록에 둔다. 개인별 로깅 설정만 Git에서 제외된 `application-local.yml`에 남긴다.
7. **dev·prod 프로필 파일을 정리한다.**
   - `application-dev.yml`의 `app.cors.allowed-origins`는 환경변수로 받도록 바꾼다.
   - `application-prod.yml`은 비밀이 없는 버전으로 커밋한다. 기존 개인 파일을 `git add -f`로 강제 추가하지 않고, 커밋할 항목만 검토해 **새로 작성**한다. `.gitignore`에서 `application-prod.yml` 줄을 제거한다. 비밀값은 환경변수로 받는다.
8. **`.env` 작성 규칙을 정한다.** Spring은 `.env`를 `.properties` 형식으로, Compose와 systemd는 각자의 규칙으로 읽으므로 모두에서 같게 해석되는 형식만 허용한다.
   - `KEY=value` 한 줄 형식. `export` 접두어 금지.
   - 값을 따옴표로 감싸지 않는다.
   - 값에 `$`를 쓰지 않는다(Compose가 치환한다).
9. **`configuration.md`를 작성한다.** 변수별 설명, 비밀 여부, 환경별 필수 여부, 로컬 기본값, 서버 값을 받는 곳, 환경별 프로필 지정 방법을 적는다.

## 호환성

- `application-local.yml`에 같은 키가 남아 있으면 그 값이 공통 설정의 placeholder보다 우선하므로, placeholder 도입만으로는 기존 팀원의 로컬 실행이 깨지지 않는다.
- 프로필 기본값 제거는 IDE로 실행하던 팀원에게 영향을 준다. 02와 함께 병합하고 전환 안내에 포함한다.

## 진행 상황

**상태: 구현 완료, PR 전** (2026-09-25, 브랜치 `chore/docker-local-env`, 커밋 `5bf91c0` + IDE 실행 설정 후속 커밋 예정). 02와 함께 병합한다.

| 할 일 | 상태 | 비고 |
| --- | --- | --- |
| 1. 설정 키 대조 | 완료 | 코드의 `@Value`·`@ConfigurationProperties`와 대조 |
| 2. 환경변수 목록 확정 | 완료 | `configuration.md`. KOPIS·메일·지도 키는 "기능 사용 시"(빈 값 기본), OAuth 값은 Spring Security 때문에 로컬에서도 필수 |
| 3. 공통 `application.yml` placeholder | 완료 | |
| 4. 프로필 기본값 제거 | 완료 | `bootRun`만 `local` 기본. **시작 실패 검사 코드는 미결정**(README 미정 결정) |
| 5. 테스트 프로필 명시 | 완료 | |
| 6. local 전용 블록 | 완료 | `ddl-auto: update`, CORS·OAuth 콜백 local 기본값 |
| 7. dev·prod 프로필 파일 | 완료 | `application-prod.yml`은 비밀 없는 버전을 새로 작성 |
| 8. `.env` 작성 규칙 | 완료 | `configuration.md`에 기재. `.env.example` 반영은 02 |
| 9. `configuration.md` 작성 | 완료 | |

- 변경 전 기준선: `main`에서도 `FindTheatreApplicationTests`가 `app.oauth2.redirect-uri` 누락으로 실패했다. 이번 변경으로 해결됐다.

## 확인 체크리스트

- [x] 코드의 필수 설정(`app.cors.allowed-origins`, `app.oauth2.redirect-uri`, `jwt.*`, OAuth registration 등)이 모두 변수 목록이나 커밋된 설정에 있다.
- [x] 공통 설정에 `localhost`가 하드코딩되지 않았다(기본값으로만 존재).
- [x] 저장소에 비밀값이 없다: DB·Valkey 비밀번호, JWT 비밀키, KOPIS 키, OAuth client secret, 메일 비밀번호, 지도 키.
- [x] 커밋할 `application-prod.yml`이 새로 작성한 파일이고 비밀값이 없다.
- [x] 프로필 없이 jar를 실행하면 local 설정이 적용되지 않는다. (`default` 프로필로 뜨고 `application-local.yml`·local 블록 값이 쓰이지 않음을 확인)
- [x] `./gradlew bootRun`에서 `local` 프로필로 뜨고 `.env` 값을 읽는다. (`/v3/api-docs` 200 확인)
- [x] IDE 실행 구성에서 `local` 프로필로 뜬다. (VS Code Run 버튼으로 확인: 공유 `.vscode/settings.json`의 `java.debug.settings.vmArgs`가 `-Dspring.profiles.active=local`을 넘기고, 로그에 `The following 1 profile is active: "local"` 표시. IntelliJ는 가이드 안내로 대체)
- [x] `FindTheatreApplicationTests`가 `@ActiveProfiles("local")`로 통과한다. (전체 테스트 5개 통과)
- [ ] `APP_OAUTH2_REDIRECT_URI` 로컬 값을 프론트 라우트와 대조했다. — **대기:** 프론트 퍼블리싱 진행 중. 프론트 저장소(로컬 체크아웃 `da49ba3`)에 `/oauth/callback` 경로가 아직 없음. 경로가 생기면 대조하고, 다르면 local 기본값만 바꾼다. 개발 서버 포트 3000은 CORS 기본값과 일치.
- [x] `configuration.md`와 `.env.example`의 변수 목록이 일치한다. (02에서 작성, 20개 일치. `.env.example`에서는 local 기본값이 있는 `APP_*` 2개를 주석으로 둠)
