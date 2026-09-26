# 로컬 환경설정 가이드 (application-local.yml)

`application-local.yml`은 `.gitignore` 대상이라 각자 로컬에 직접 만들어야 합니다. JWT/이메일 인증 PR(#23, #24)이 반영되면서 설정 항목이 늘어나, 지금 시점 기준 **전체 파일**을 한 곳에 정리했습니다.

## 사전 준비

1. 로컬 PostgreSQL, Redis 실행 중이어야 함
   - Docker로 띄운다면 `docker compose up -d`
   - 로컬에 직접 설치한 Postgres/Redis를 쓴다면, 아래 설정값(계정/DB명/포트)에 맞춰 role과 database를 미리 만들어두세요.
2. 아래 전체 내용을 `src/main/resources/application-local.yml`로 저장

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/findtheatre
    username: findtheatre
    password: local_password
    driver-class-name: org.postgresql.Driver
  jpa:
    hibernate:
      ddl-auto: update
  data:
    redis:
      host: localhost
      port: 6379
  mail:
    host: smtp.gmail.com
    port: 587
    username: showmoa.noreply@gmail.com
    password: "<단톡방에 공유된 앱 비밀번호>"
    properties:
      mail:
        smtp:
          auth: true
          starttls:
            enable: true

kopis:
  base-url: http://kopis.or.kr/openApi/restful
  api-key: "<팀 Notion 참고>"

jwt:
  secret: "find-theatre-local-jwt-secret-key-please-change-in-production-32bytes-minimum"
  access-token-expiration: 1800000
  refresh-token-expiration: 1209600000
```

`findtheatre` role/database가 로컬 Postgres에 아직 없다면 먼저 만들어야 합니다 (Docker로 띄웠다면 이미 준비되어 있어 건너뛰어도 됩니다).

```bash
psql -d postgres -c "CREATE ROLE findtheatre WITH LOGIN PASSWORD 'local_password';"
psql -d postgres -c "CREATE DATABASE findtheatre OWNER findtheatre;"
```

## 섹션별 설명

### `spring.datasource` / `spring.data.redis`
로컬 Postgres/Redis 연결 정보입니다. Docker든 직접 설치든, 위 값(포트 5432/6379, 계정 findtheatre)에 맞춰져 있으면 그대로 쓰면 됩니다. 다르게 설치했다면 본인 환경에 맞게 값을 바꾸세요.

### `spring.mail`
이메일 인증(`/api/email/send`, 회원가입, 비밀번호 찾기)에 필요합니다.

- **이 설정이 없으면 서버 자체가 켜지지 않습니다.** `JavaMailSender` 빈을 만들지 못해 애플리케이션 시작 단계에서 실패합니다.
- `username`은 팀 공용 발송 계정(`showmoa.noreply@gmail.com`)을 그대로 사용합니다.
- `password`는 이 계정의 앱 비밀번호(계정 로그인 비밀번호 아님)이며, 단톡방에 공유되어 있습니다.

### `kopis`
KOPIS Open API 연동에 필요합니다. `api-key`는 팀 Notion에서 확인하세요. (KOPIS 데이터 적재 자체는 [`kopis-import-guide.md`](./kopis-import-guide.md) 참고)

### `jwt`
로그인/토큰 발급에 필요합니다.

- `secret`은 로컬 개발용으로 팀 전체가 동일한 값을 사용합니다.
- `access-token-expiration`: Access Token 유효기간(ms). 기본값 1800000 = 30분.
- `refresh-token-expiration`: Refresh Token 유효기간(ms). 기본값 1209600000 = 14일.

## 문제 해결

| 증상 | 원인 / 해결 |
| --- | --- |
| `Unable to determine Dialect without JDBC metadata` | Postgres가 안 켜져있음. Docker라면 `docker compose up -d`, 로컬 설치라면 서비스 실행 여부 확인 |
| `Web server failed to start. Port 8080 was already in use` | 이미 다른 프로세스가 8080 포트 사용 중. 기존 서버 종료 후 재시도 |
| 서버 시작 자체가 실패하며 `JavaMailSender` 관련 에러 | `spring.mail` 섹션 누락. 위 전체 예시 참고해서 추가 |
| 이메일 인증 API 호출 시 401/403 | `jwt.secret` 등 `jwt` 섹션 누락 여부 확인 |
| `password authentication failed`, `role ... does not exist` | 위 "사전 준비"의 role/database 생성 명령 다시 확인 |

## 참고

- `kopis.api-key`, `spring.mail.password`, `jwt.secret` 등 민감한 값은 이 문서에도, 코드 저장소에도 직접 적지 않습니다. 팀 Notion 또는 단톡방에서 확인하세요.
- 새 설정 항목이 추가되면 이 문서도 함께 업데이트해주세요.
- `./gradlew build`(테스트)는 개발 DB가 아니라 테스트 전용 DB를 씁니다. 처음 한 번 준비가 필요합니다: [`test-db-guide.md`](./test-db-guide.md)
