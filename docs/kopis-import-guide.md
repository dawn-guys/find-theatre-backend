# KOPIS 공연 데이터 로컬 적재 가이드

KOPIS Open API에서 공연 데이터를 가져와 로컬 DB(`performances`, `theatres`)에 채워 넣는 방법입니다. 지금은 **일회성 스크립트**로만 존재합니다 (관리자 API나 정기 스케줄러가 아닙니다).

## 사전 준비

1. `feature/kopis-performance-import` 브랜치 (또는 이후 머지된 `main`)
2. 로컬 PostgreSQL, Redis 실행 중이어야 함
   - `docker compose up -d`로 띄우거나, 로컬에 직접 설치한 Postgres/Redis를 써도 됩니다.
3. `src/main/resources/application-local.yml` 준비 (`.gitignore` 대상이라 각자 만들어야 함)

   ```yaml
   spring:
     datasource:
       url: jdbc:postgresql://localhost:5432/<db명>
       username: <db계정>
       password: <db비밀번호>
       driver-class-name: org.postgresql.Driver
     jpa:
       hibernate:
         ddl-auto: update

   kopis:
     base-url: http://kopis.or.kr/openApi/restful
     api-key: <발급받은 키, 팀 Notion 참고>
   ```

   `db계정`/`db비밀번호`에 해당하는 role과 database가 로컬 Postgres에 없다면 먼저 만들어야 합니다.

   ```bash
   psql -d postgres -c "CREATE ROLE <db계정> WITH LOGIN PASSWORD '<db비밀번호>';"
   psql -d postgres -c "CREATE DATABASE <db명> OWNER <db계정>;"
   ```

## 실행 방법

```bash
./gradlew bootRun --args='--spring.profiles.active=local,kopis-import'
```

- `KopisPerformanceImportRunner`는 `kopis-import` 프로파일이 켜져 있을 때만 실행됩니다. 그냥 `./gradlew bootRun`(=`local` 프로파일만)으로 평소처럼 앱을 띄울 때는 KOPIS를 호출하지 않습니다 — 로컬 개발 중 앱을 띄울 때마다 API가 차단되는 걸 막기 위한 안전장치입니다. **적재가 필요할 때만** 위 명령으로 `kopis-import`를 함께 켜서 실행하세요.
- `--args`로 넘기는 이유: `SPRING_PROFILES_ACTIVE` 환경변수 방식은 셸/OS(zsh vs PowerShell 등)에 따라 문법이 다르고 Gradle 데몬에 제대로 전달 안 되는 경우가 있어, Spring Boot 애플리케이션 인자로 직접 넘기는 이 방식이 더 확실합니다.
- 앱이 뜨면서 `KopisPerformanceImportRunner`가 자동으로 실행되어, 하드코딩된 기간(현재 2026-09-15 ~ 2026-10-15, 로컬용 표본 1개월치)의 공연을 가져와 저장합니다. 더 넓은 기간이 필요하면 `KopisPerformanceImportRunner`의 날짜를 수정한 뒤 다시 실행하세요 — 단, 범위가 넓을수록 오래 걸리고 차단 위험도 커집니다.
- 적재가 끝나면 콘솔에 아래처럼 출력됩니다. 이후엔 웹 서버가 계속 떠 있으니 Ctrl+C로 종료하면 됩니다.

  ```
  KOPIS 공연 적재 종료 - 신규: N건, 스킵(이미 존재): N건, 실패: N건
  ```

## 알아두면 좋은 점

- **재실행해도 안전합니다.** `kopisId`(공연 ID) 기준으로 이미 저장된 공연은 건너뜁니다. 중간에 실패해도 다시 실행하면 이어서 채웁니다.
- **극장(Theatre)은 자동으로 만들어집니다.** 공연상세 API의 `mt10id`로 새 시설을 만나면, 공연시설상세(`/prfplc/{id}`) API로 주소/위경도/전화/웹사이트를, 공연시설목록 이름검색으로 sido/gugun을 채워서 저장합니다(시설당 API 호출 2번 추가). 이미 있는 극장은 재사용만 하고 다시 조회하지 않습니다.
  - KOPIS에 등록된 공연시설 전체를 미리 다 가져오는 방식도 시도해봤지만, 시간이 너무 오래 걸려서 **실제로 공연이 참조하는 극장만** 그때그때 만드는 지금 방식으로 되돌렸습니다.
- **장르(`genre`)는 KOPIS 원본 값이 아니라 서비스 카테고리로 변환해서 저장됩니다** (`KopisPerformanceMapper`의 `GENRE_CATEGORIES`): 연극/뮤지컬/대중음악→콘서트/서양음악(클래식)·한국음악(국악)→클래식·국악, 그 외(무용/서커스·마술/복합 등)는 전부 "기타"로 저장됩니다.
- **KOPIS 호출 속도 제한에 주의하세요.** 공식 제한은 "초당 10회 초과 시 서비스 중단"이지만, 실제로는 훨씬 보수적으로(누적 호출량 기준으로 추정) 일시 차단이 걸리는 걸 확인했습니다.
  - 모든 KOPIS 호출은 공용 `KopisApiThrottle`을 거칩니다: 매 호출 사이 150ms 대기 + 10회마다 5초씩 추가 대기.
  - 차단(`Request Blocked`)이 감지되면 즉시 포기하지 않고 **1분 → 2분 → 4분 → 8분 → 16분**으로 점점 늘려가며 최대 5회까지 자동 재시도합니다. 재시도 중엔 `경고: KOPIS 호출 실패(시도 N/5), X초 후 재시도` 로그가 찍힙니다. 5회를 다 실패하면(최대 약 31분) 그때 비로소 전체 적재를 중단합니다.
  - **같은 API 키/IP로 개인적인 curl 테스트를 반복하지 마세요.** 실행 전 미리 확인해보고 싶다면 최소한으로 줄이는 걸 권장합니다.

## 문제 해결

| 증상 | 원인 / 해결 |
| --- | --- |
| `경고: KOPIS 호출 실패(시도 N/5), X초 후 재시도`가 반복됨 | 정상 동작입니다 — 차단 감지 후 자동 재시도 중입니다. 최대 약 31분까지는 기다려보세요. |
| `KOPIS 호출 실패로 적재를 중단합니다`가 뜨고 앱이 멈춤 | 재시도(5회)까지 다 실패한 것입니다. 시간을 두고(수십 분~) 다시 실행하세요. 재실행해도 이미 저장된 건 건너뛰므로 안전합니다. |
| `relation "performances" does not exist` 등 스키마 관련 오류 | `ddl-auto: update`인지 확인. 그래도 안 되면 DB를 비우고 처음부터 다시 띄워보세요. |
| DB 연결 오류 (`password authentication failed`, `role ... does not exist`) | 위 "사전 준비"의 role/database 생성 명령을 다시 확인하세요. |

## 참고

- KOPIS Open API 이용 시 출처 표기가 필요합니다: `(재)예술경영지원센터 공연예술통합전산망, www.kopis.or.kr`. 이 데이터를 화면 등에 노출할 때는 출처를 함께 표기하세요.
