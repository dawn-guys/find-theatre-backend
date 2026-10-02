# KOPIS 공연 데이터 매일 동기화 계획 (개발·운영 서버)

## 배경

지금 KOPIS 연동은 로컬용 일회성 적재(`kopis-import` 프로필, 2026-09-15~10-15 고정)뿐이고, **이미 있는 공연은 건너뛰기만 하고 갱신하지 않는다.** 개발·운영 서버는 공연 데이터를 계속 최신으로 유지해야 하므로, 매일 새벽 KOPIS를 호출해 **새 공연은 insert, 바뀐 공연은 update**하는 스케줄 작업을 만든다.

## 확정된 결정

| 항목 | 결정 | 이유 |
| --- | --- | --- |
| 조회 범위 | 실행일 기준 **오늘-30일 ~ 오늘+89일 (총 120일)** | 이미 시작한 공연의 변경도 잡기 위해 과거 30일 포함. KOPIS는 한 번에 31일까지만 조회되므로 31일 구간 4개로 나눠 조회한다. |
| 변경분 갱신 | 매일 **KOPIS가 최근 7일 안에 등록·수정됐다고 알려준 공연** | 공연목록 API의 `afterdate`("해당일자 이후 등록/수정된 항목만")를 쓴다. 날짜 단위이고 KOPIS 반영이 늦을 수 있어 어제가 아니라 7일 전부터 조회한다(2026-09-25 확인: `afterdate=어제` → 0건, `일주일 전` → 100건). |
| 놓친 갱신 복구 | **요일별 조각 재검증** — 기존 공연을 공연 ID 해시로 7조각에 고정 배정하고, 매일 그날 요일의 조각을 상세 조회해 갱신 | 변경분 방식만으로는 갱신 실패가 7일을 넘기면 다시 잡히지 않는다. 한 번에 전체를 재검증하면(약 3,500건) 시간 한도에 걸려 매주 같은 뒷부분이 계속 빠질 수 있다. 하루 약 1/7(약 500건, 5~6분)이라 한도에 걸릴 일이 거의 없고, 저장할 상태도 스키마 변경도 없다. |
| 실행 시각 | **prod 04:00, dev 06:00 (KST)** | dev·prod가 같은 KOPIS 키를 쓰고, 서버마다 스로틀이 호출량을 공유하지 않는다. 서버는 UTC이므로 `zone = "Asia/Seoul"`을 명시한다. |
| 실행 시간 한도 | **110분이 지나면 새 작업을 시작하지 않는다** | 보통 prod가 dev 시작 전에 끝나게 하기 위함이다. 종료 시각을 보장하지는 않는다 — 아래 "중단 처리" 참고. |
| HTTP 타임아웃 | **연결 5초, 응답 30초** | 지금은 타임아웃이 없어 응답이 오지 않으면 재시도·백오프로 넘어가지도 못하고 무한정 기다릴 수 있다. |
| 실행 환경 | **dev·prod 프로필에서만** | 로컬에서 앱을 띄울 때 KOPIS를 호출하지 않는다. 로컬 적재는 기존 `kopis-import` 그대로. |
| 스키마 | **변경 없음** | 서버는 `ddl-auto: validate`라 컬럼이 늘면 번호 SQL 스크립트가 필요하다. 기존 컬럼만 쓴다. |
| 동시 실행 | 분산 락 없음 | 서버마다 앱 인스턴스가 하나(앱 컨테이너 1개)다. |

### 복구 보장 범위

- **새 공연 누락:** 다음 실행에서 보충된다(목록 전체를 매일 보므로).
- **최근 7일 안의 변경:** 7일 동안 한 번이라도 실행이 끝까지 가면 반영된다.
- **그보다 오래된 변경·갱신 실패:** 그 공연이 속한 조각의 요일 실행이 해당 공연까지 처리하면 반영된다. 그 요일 실행이 중단되면 다음 주 같은 요일로 밀린다. 매일 결과가 `ABORTED`로 반복되면 복구되지 않으므로, 이는 로그로 감지해 원인을 해결해야 하는 상황이다.

## 동기화 방식

동기화 모드는 두 가지다.

- **insert만 (로컬 적재 러너):** 아래 2의 "DB에 없는 공연 insert"만 한다. 기존 공연은 어떤 경우에도 수정하지 않는다 — 변경분 갱신, 조각 재검증, 범위 밖 재검증을 모두 하지 않는다.
- **일일 동기화 (서버 스케줄러):** 아래 1 → 2 → 3을 모두 한다.

1. **변경분 갱신:** 목록을 `afterdate=오늘-7`로 조회 → 나온 공연을 상세 조회해 **upsert**(없으면 insert, 있으면 update).
2. **전체 목록 처리:** 목록을 `afterdate` 없이 조회하면서 공연마다
   - DB에 **없으면** → 상세 조회 후 insert
   - 있고 **오늘 요일의 조각이면** → 상세 조회 후 update
   - 그 외 → 상세 조회 없이 스킵

   목록에서 본 공연 ID를 모두 기억한다.
3. **범위 밖 이동 재검증:** DB에서 공연 기간이 조회 범위와 겹치는데 **2의 목록에는 없던** 공연을 찾아, ID로 상세 재조회해 갱신한다. 일정이 범위 밖(예: +89일 이후)으로 연기돼 목록에서 빠진 공연의 옛 일정이 남는 것을 막는다. KOPIS에 상세가 없으면(삭제 등) 로그만 남긴다(삭제는 범위 밖). **2의 목록 조회가 모든 구간에서 정상 완료된 경우에만** 실행한다 — 도중에 멈춘 목록으로 판단하면 멀쩡한 공연을 "빠졌다"고 오판한다.

- **조각 배정:** `Math.floorMod(kopisId.hashCode(), 7)`이 오늘 요일 번호(월=0 … 일=6)와 같으면 오늘의 조각이다. `String.hashCode`는 Java 명세로 값이 정해져 있어 서버·재시작과 무관하게 항상 같은 조각에 배정된다.
- **중복 방지:** 기간이 긴 공연은 31일 구간 여러 개의 목록에 모두 나온다. 한 실행 안에서 상세 조회·저장한 공연 ID를 기억해 두고, 다시 나오면 건너뛴다(1에서 처리한 공연도 2에서 다시 조회하지 않는다).

### 실행 결과

동기화는 건수와 함께 **결과 상태**를 반환한다. **최종 상태는 3(범위 밖 재검증)까지 끝난 뒤 확정**하며, 1·2·3 어느 단계에서 생긴 일이든 합산한다.

| 상태 | 조건 |
| --- | --- |
| `ABORTED` | 어느 단계에서든 KOPIS 호출 실패(재시도 5회 소진), 실행 시간 한도 도달, 인터럽트(서버 종료 등), DB 접속 불가, 그 밖에 공연 1건의 문제가 아닌 오류(목록 처리 중 DB 조회 실패 등) |
| `PARTIAL` | 중단은 없었지만, 어느 단계에서든 개별 공연 처리 실패가 있거나, 어떤 구간이 페이지 상한에 걸림 |
| `SUCCESS` | 모든 단계를 끝까지 했고 실패 0건 |

- 3(범위 밖 재검증)은 1·2가 `ABORTED`이거나 페이지 상한에 걸렸으면 건너뛴다. 3을 하다가 KOPIS 호출이 실패하면 최종 결과는 `ABORTED`, 개별 저장이 실패하면 `PARTIAL`이다.
- 중단·상한 시에는 **어느 단계·구간·페이지에서, 왜** 멈췄는지 함께 반환한다. 상한은 단계별로 따로 남는다(같은 구간에서 변경분·전체 목록이 모두 걸리면 두 건).
- 어떤 오류로 끝나든 `sync()`는 예외를 밖으로 던지지 않고 결과와 종료 요약을 남긴다.
- 지금 코드는 KOPIS 오류를 잡고 정상 반환하고, 페이지 상한에 걸려도 다음 구간으로 넘어간다. 그래서 `실패: 0건`이어도 다 끝났다는 보장이 없다. 이 상태 구분으로 해결한다.
- 페이지 상한 경고는 "상한 페이지까지 모두 데이터가 있었을 때"만 낸다(지금은 마지막 페이지가 딱 상한 번호여도 경고가 난다).

### 중단 처리

- **인터럽트를 공연 1건의 오류로 삼키지 않는다.** 지금 `KopisApiThrottle`은 인터럽트 시 `IllegalStateException`을 던지는데, 동기화 루프의 공연별 `catch (Exception e)`가 이를 잡고 다음 공연으로 넘어간다. 전용 예외(중단 신호)로 바꿔 `RestClientException`처럼 실행 전체를 멈추게 한다. 인터럽트 플래그는 복원한다.
- **실행 시간 한도는 "새 작업을 시작하지 않는 한도"다. 진행 중인 작업을 강제로 끊지 않으며, 종료 시각을 보장하지 않는다.**
  - 매 KOPIS 호출과 백오프 대기 전에 확인해, 한도가 지났으면 시작하지 않고 `ABORTED`로 끝낸다. 백오프 대기가 한도를 넘기게 되면 기다리지 않고 바로 끝낸다.
  - 이미 시작한 작업은 끝까지 간다. 대기 시간이 제한되는 것은 HTTP 호출(연결 5초 + 응답 30초)과 DB 커넥션 획득(HikariCP 기본 30초)뿐이고, **DB 잠금 대기에는 제한이 없다.** 그래서 110분 뒤 언제 끝나는지 보장할 수 없다.
  - dev 시작(06:00)까지 10분 여유를 두지만, **두 서버의 실행 겹침을 보장해서 막지는 않는다.** 겹치더라도 dev·prod는 DB가 달라 데이터 충돌은 없고, 같은 KOPIS 키의 호출량이 잠시 합쳐질 뿐이다. 그로 인해 차단되면 재시도·백오프를 거치고, 최악의 경우 `ABORTED`로 끝나 다음 날 실행이 복구한다.

## 진행 방식

- 한 번에 다 하지 않고 **아래 단계 순서대로** 진행한다.
- 각 단계가 끝나면 **체크리스트를 모두 확인한 뒤** 다음 단계로 넘어간다. 체크리스트가 통과하지 않으면 다음 단계를 시작하지 않는다.
- 단계마다 커밋을 나눈다(브랜치 `feature/kopis-daily-sync`).
- **실제 KOPIS 호출은 5단계에서만** 한다. 1~4단계는 테스트로 확인해서 API 차단 위험을 줄인다.

---

## 1단계. KOPIS 호출 준비와 안전장치

**목표:** 변경분 조회를 준비하고, 서버에서 오래 돌아도 멈출 수 있게 만든다. 로컬 적재 러너의 동작은 바뀌지 않는다.

**변경 파일:** `external/kopis/KopisClient.java`, `config/KopisClientConfig.java`, `external/kopis/KopisApiThrottle.java`, `external/kopis/KopisPerformanceSyncService.java`(호출부)

**할 일**

1. `fetchPerformances`에 `LocalDate afterDate` 파라미터(null 허용)를 추가한다. null이 아니면 `afterdate=yyyyMMdd`를 붙인다. 호출부는 한 곳(`fetchPage`)뿐이고 `null`을 넘긴다.
2. `KopisClientConfig`에 연결 5초·응답 30초 타임아웃을 설정한다. 타임아웃은 `RestClientException`(`ResourceAccessException`)이라 기존 재시도·백오프를 그대로 탄다.
3. 중단 신호용 예외를 만들고, `KopisApiThrottle`의 인터럽트 처리를 이 예외로 바꾼다. 동기화 루프에서 공연별 `catch`가 이 예외를 삼키지 않고 다시 던지게 한다.
4. 테스트: `MockRestServiceServer`로 요청 URL 검증, 인터럽트 시 중단 예외 전파 검증.

**진행 상황:** 완료. `./gradlew build`만 기존 설정 문제로 보류했다가 2단계에서 해결했다(아래 참고).

**확인 체크리스트**

- [x] `afterDate`를 넘기면 요청 URL에 `afterdate=yyyyMMdd`가 붙고, `null`이면 없다(테스트).
- [x] 기존 파라미터(`service`, `stdate`, `eddate`, `cpage`, `rows`)가 그대로다(테스트).
- [x] `kopisRestClient`에 연결·응답 타임아웃이 설정돼 있다(코드 확인).
- [x] 스로틀 대기 중 인터럽트가 오면 중단 예외가 나고 인터럽트 플래그가 유지된다(테스트).
- [x] 동기화 루프가 중단 예외를 공연 1건의 오류로 처리하지 않고 실행을 멈춘다(테스트). 공연별 `catch`를 수정 전으로 되돌리면 이 테스트가 실패하는 것도 확인했다.
- [x] `./gradlew build` 통과. → **2단계에서 해결.** 1단계 시점에는 KOPIS 관련 테스트를 포함해 나머지 테스트는 모두 통과하고, `contextLoads`만 실패한다. 원인은 이번 변경이 아니라 소셜 로그인 핸들러(`OAuth2LoginSuccessHandler`, `OAuth2LoginFailureHandler`)가 요구하는 `app.oauth2.redirect-uri`가 커밋된 설정과 로컬 설정 어디에도 없는 것이다. 2단계에서 `contextLoads`를 테스트 프로필로 옮기면서 `application-test.yml`에 테스트용 값을 넣어 해결한다.

## 2단계. 기존 공연을 update할 수 있게 만들기

**목표:** KOPIS 상세 응답으로 이미 저장된 공연을 갱신할 수 있게 한다. 아직 동기화 흐름에는 연결하지 않는다.

**변경 파일:** `performance/Performance.java`, `performance/PerformanceRepository.java`, `external/kopis/KopisPerformanceWriter.java`(신규), `src/test/resources/application-test.yml`(신규), 테스트 DB 이름 확인 장치(신규, 테스트 코드), `scripts/local-test-db-setup.sql`(신규), `src/test/.../FindTheatreApplicationTests.java`, `build.gradle`

**할 일**

1. `Performance.updateFrom(Performance source)`: KOPIS에서 온 필드 전부와 `theatre`를 복사한다.
   - 복사하지 않는 것은 `id`, `kopisId`, **로컬 감사 필드 `createdAt`·`updatedAt`**뿐이다. KOPIS 원본 시각인 `kopisRegisteredAt`·`kopisUpdatedAt`은 원본에 맞춰 **복사한다.**
   - 컬렉션(`introImageUrls`, `ticketingSites`)은 새 리스트로 바꾸지 않고 `clear()` + `addAll()`로 교체한다. 범용 setter는 추가하지 않는다(`Theatre.updateFacilityDetails`와 같은 방식).
   - 매퍼(`KopisPerformanceMapper.toEntity`)를 그대로 재사용한다: 상세 응답으로 새 `Performance`를 만들고 기존 엔티티에 `updateFrom`한다. 필드 목록을 두 곳에 중복으로 쓰지 않는다.
2. `PerformanceRepository`에 `Optional<Performance> findByKopisId(String kopisId)` 추가.
3. `KopisPerformanceWriter`(신규 빈): `@Transactional upsert(KopisPerformanceDetailItem detail, Theatre theatre)` — 있으면 `updateFrom`, 없으면 `save`. 신규인지 갱신인지 반환한다.
   - **별도 빈인 이유:** 지연 로딩되는 `@ElementCollection`을 `clear()`하려면 트랜잭션 안이어야 한다(`open-in-view: false`). 같은 클래스 안에서 `@Transactional` 메서드를 호출하면 프록시를 거치지 않아 트랜잭션이 적용되지 않는다.
   - **KOPIS HTTP 호출은 트랜잭션 밖에서 끝낸다.** 백오프 대기 동안 DB 커넥션을 잡고 있지 않기 위함이다. writer는 이미 받아온 상세 응답과 극장만 받는다.
4. **모든 DB 연동 테스트를 테스트 전용 DB·전용 계정으로 격리한다.** 새 writer 테스트만이 아니라 기존 `FindTheatreApplicationTests`(지금은 프로필 지정 없는 `@SpringBootTest`라 로컬 개발 DB에 붙고, `ddl-auto: update`로 스키마까지 고칠 수 있음)도 포함한다. 같은 DB 안에서 스키마만 나누는 방식은 스키마를 생략한 SQL이 기존 테이블에 닿을 수 있어 격리를 보장하지 못하므로 쓰지 않는다.
   - **보호는 두 겹이다.**
     - **실제 보호 — DB와 계정 권한:** 테스트 DB `findtheatre_test`를 기존 PostgreSQL 안에 따로 두고, 그 DB의 소유자인 **테스트 전용 계정 `findtheatre_test`**(superuser 아님)로만 접속한다. 이 계정은 개발 DB 테이블에 권한이 없어서, 설정을 잘못해 개발 DB를 가리켜도 테이블을 만들거나 지우거나 고칠 수 없다. 개발 DB 계정(Compose의 `POSTGRES_USER`는 superuser)은 테스트에 쓰지 않는다.
     - **보조 장치 — DB 이름 확인:** 테스트 컨텍스트가 시작할 때 **빈을 만들기 전에**(DataSource·Hibernate 초기화 전) 접속 URL의 DB 이름을 확인해, `_test`로 끝나지 않으면 즉시 실패시킨다. `test` 프로필에서만 동작하는 테스트 코드로 둔다. (구현: `src/test/.../support/TestDatabaseGuard`(`ApplicationContextInitializer`)를 `src/test/resources/META-INF/spring.factories`로 모든 스프링 부트 테스트에 등록.)
   - `application-test.yml`: 로컬 설정의 DB 주소·계정을 물려받지 않고 테스트 DB를 명시한다.
     - URL: `jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${TEST_DB_NAME:findtheatre_test}`. 호스트·포트는 개발 DB와 같은 PostgreSQL을 가리키므로, 포트를 바꿔 쓰거나 다른 호스트의 PostgreSQL을 쓰는 환경도 같은 값을 주면 되고 DB 이름만 달라진다.
     - 계정: `${TEST_DB_USERNAME:findtheatre_test}` / `${TEST_DB_PASSWORD:findtheatre_test}`. 로컬 전용 테스트 계정이라 기본 비밀번호를 둔다(서버에는 만들지 않는다).
     - `ddl-auto`는 `create-drop`. 테스트 DB에는 지켜야 할 데이터가 없다.
     - 앱 전체를 띄우는 데 필요한데 커밋된 설정에도, `local-setup-guide.md`의 `application-local.yml` 예시에도 없는 값은 테스트용 가짜 값을 둔다. 그 예시대로 만든 개인 설정이면 추가 설정 없이 `./gradlew build`가 통과하게 하기 위함이다(1단계에서 보류한 항목). (PR 전 `main` 병합 후: 설정이 `.env` 방식으로 바뀌어 이 가짜 값들은 제거했다. 해당 값은 `.env`와 `local` 프로필 기본값에서 온다.) `jwt`·`spring.mail` 등은 여전히 `local` 프로필에서 가져오므로 `application-local.yml` 자체는 필요하다(6단계 문서 점검에서 문구 정정). 구현하면서 확인한 값은 `app.oauth2.redirect-uri`, `app.cors.allowed-origins`, OAuth2 클라이언트 등록(`spring.security.oauth2.client.registration.google` — 없으면 `ClientRegistrationRepository` 빈이 없어 `SecurityConfig`가 실패) 세 가지다.
   - 적용 방법(둘 다 한다):
     - `build.gradle`의 `test` 태스크에 `spring.profiles.active=local,test`를 시스템 속성으로 준다. `./gradlew build`로 도는 모든 테스트에 적용되고, 앞으로 추가될 테스트가 프로필 지정을 빠뜨려도 막아준다.
     - DB 연동 테스트 클래스(`FindTheatreApplicationTests`, writer 테스트)에 `@ActiveProfiles({"local", "test"})`를 붙인다. IDE가 Gradle 없이 테스트를 돌릴 때를 위한 것이다. (`chore/docker-local-env`가 같은 줄에 `@ActiveProfiles("local")`을 넣어 머지 시 작은 충돌이 난다 → `{"local", "test"}`로 해결.)
   - **테스트 DB 준비 스크립트** `scripts/local-test-db-setup.sql`(신규): 테스트 계정, 테스트 DB(소유자는 테스트 계정), PostGIS 확장(이미지에 있을 때만)을 준비한다. 여러 번 실행해도 안전해야 하지만, **이미 있는 객체를 무조건 유지하지는 않는다** — 잘못된 권한까지 유지되면 위의 "실제 보호" 전제가 깨지기 때문이다.
     - **검증을 먼저 모두 하고, 통과했을 때만 만든다.** 하나라도 기대와 다르면 아무것도 바꾸지 않고 오류로 멈춘다(`psql -v ON_ERROR_STOP=1`, 검증은 `RAISE EXCEPTION`).
     - 계정이 이미 있으면 확인: superuser 아님, `CREATEDB`·`CREATEROLE`·`REPLICATION`·`BYPASSRLS` 없음, 다른 역할의 멤버가 아님(`pg_auth_members`에 없음 — 역할 상속으로 권한을 물려받지 않게).
     - DB가 이미 있으면 확인: 소유자가 테스트 계정.
     - 없는 것만 만든다: 계정은 `NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS`로, DB는 `OWNER` 테스트 계정으로. 기존 계정의 비밀번호는 바꾸지 않는다.
     - 검증에 실패하면 원인(예: 같은 이름의 superuser 계정)을 사람이 확인해 직접 정리한 뒤 다시 실행한다. 스크립트가 자동으로 권한을 고치거나 지우지 않는다.
     - 계정·DB 이름은 psql 변수(`test_user`, `test_db`, 기본값 `findtheatre_test`)로 바꿀 수 있게 한다. 사람마다 테스트 DB를 나눌 때와, 아래 체크리스트의 실패 확인을 검증용 이름으로 할 때 쓴다. `test_db`도 `_test`로 끝나야 하며, 아니면 멈춘다.
     - Docker 이미지의 초기화 스크립트(`docker-entrypoint-initdb.d`)는 **데이터 디렉터리가 비어 있을 때만** 실행돼서 기존 볼륨이 있는 팀원에게는 적용되지 않는다. 그래서 초기화 스크립트에만 기대지 않고, 이 스크립트를 관리자 계정으로 직접 실행한다. 볼륨을 지울 필요가 없다.
     - 실행 예: `docker compose exec -T postgres psql -v ON_ERROR_STOP=1 -U <POSTGRES_USER> -d postgres -v test_password=... -f - < scripts/local-test-db-setup.sql`. Docker가 아니면 관리자 계정으로 `psql -v ON_ERROR_STOP=1 -f`로 실행한다. `CREATE DATABASE`는 트랜잭션 안에서 실행할 수 없으므로 `--single-transaction`은 쓰지 않는다. 기존 설정 불일치는 변경 전에 차단한다. 생성 도중 장애로 일부만 생성될 수 있으나(예: 계정만 만들어지고 DB 생성 실패), 재실행하면 검증 후 누락된 작업을 완료한다 — 스크립트가 만든 계정은 검증을 통과하므로 이어서 DB를 만든다.
     - PostGIS 확장은 PR #34(PostGIS 거리 계산)가 들어오면 테스트에서도 필요하므로 미리 준비한다. `CREATE EXTENSION`은 관리자 권한이 필요해 이 스크립트에서 만든다.
   - **같은 PostgreSQL을 여러 사람이 공유한다면** `create-drop`이 서로의 테스트를 망가뜨리지 않게 사람마다 `TEST_DB_NAME`을 나눈다(예: `findtheatre_<이름>_test`). 지금은 각자 자기 PostgreSQL을 쓰므로 해당 없다.
5. 테스트:
   - `updateFrom` 단위 테스트.
   - writer DB 테스트는 **테스트 트랜잭션 없이** writer 빈을 직접 호출한다(테스트 트랜잭션 안에서 부르면 writer의 `@Transactional`이 빠져도 지연 로딩이 성공해 버그를 가린다). 저장 결과는 **별도 트랜잭션**(`TransactionTemplate`)에서 재조회해 확인하고, 만든 데이터는 테스트가 직접 지운다.

**진행 상황:** 완료. DB 관련 항목은 Docker(`postgis/postgis:18-3.6`, 기존 볼륨, `DB_PORT`로 접속)와 Homebrew PostgreSQL 16(PostGIS 없음) 두 환경에서 모두 확인했다. 준비 스크립트는 `docker exec -i <컨테이너> psql -v ON_ERROR_STOP=1 -U <POSTGRES_USER> -d postgres -f - < scripts/local-test-db-setup.sql`로 실행했다. PostGIS 이미지에서는 테스트 DB에 PostGIS가 제공하는 `spatial_ref_sys` 테이블이 남는데, 이는 정상이다(관리자 소유, 앱 테이블 아님).

**확인 체크리스트**

- [x] `updateFrom` 후 KOPIS 필드·`theatre`·`kopisRegisteredAt`·`kopisUpdatedAt`이 새 값이다(단위 테스트).
- [x] `updateFrom` 후 `id`, `kopisId`, `createdAt`은 그대로다(단위 테스트).
- [x] 테스트 트랜잭션 없이 writer로 기존 공연을 update하면 `LazyInitializationException` 없이 성공한다(DB 테스트).
- [x] 별도 트랜잭션에서 재조회한 공연의 두 컬렉션이 새 내용으로 교체돼 있다(DB 테스트).
- [x] 재조회한 공연의 `createdAt`은 그대로, `updatedAt`은 갱신 전보다 뒤다(DB 테스트).
- [x] upsert 도중 예외가 나면 공연 필드와 컬렉션이 모두 이전 상태로 남는다(DB 롤백 테스트). 실패를 예매처 컬렉션 INSERT에서 내도록 해서, 그보다 먼저 실행된 공연 UPDATE·컬렉션 DELETE까지 롤백되는지 SQL 로그로 확인했다.
- [x] writer의 `@Transactional`을 일부러 지우면 DB 테스트가 실패한다(한 번 확인하고 되돌림). update 테스트가 `LazyInitializationException`으로 실패했다.
- [x] 준비 스크립트를 **기존 개발 데이터가 있는 볼륨**에 볼륨 삭제 없이 적용할 수 있고, 두 번 연속 실행해도 오류 없이 끝난다. (Docker 기존 볼륨과 Homebrew 인스턴스에서 확인. 두 번째 실행은 아무것도 새로 만들지 않음.)
- [x] 준비 스크립트가 잘못된 기존 객체를 만나면 아무것도 바꾸지 않고 멈춘다. superuser 계정, 다른 역할의 멤버인 계정, 소유자가 다른 DB, `_test`로 끝나지 않는 DB 이름 네 경우 모두 멈추고 변경 없음을 확인했다. 확인은 **별도 이름의 검증용 계정·DB**로 한다(예: `tmp_check_test` 계정을 superuser로 만들어 두고 이 이름으로 스크립트 실행 → 실패, 소유자가 다른 `tmp_check_test` DB → 실패). 확인 뒤 검증용 객체는 지운다. 개발 DB·계정은 건드리지 않는다.
- [x] 테스트 계정의 속성이 기대와 같다: `pg_roles`에서 `rolsuper`·`rolcreatedb`·`rolcreaterole`·`rolreplication`·`rolbypassrls`가 모두 false, `pg_auth_members`에 멤버십 없음, 테스트 DB의 소유자. PostGIS 이미지라면 테스트 DB에 `postgis` 확장이 있다. (Docker에서 `postgis 3.6.4` 확인.)
- [x] **개발 DB에 대한 권한은 카탈로그 조회로 확인한다(실제 개발 테이블에 쓰기·삭제를 시도하지 않는다).** 관리자로 개발 DB에서:
  - 개발 테이블 중 테스트 계정이 쓸 수 있는 것이 없다: `SELECT tablename FROM pg_tables WHERE schemaname = 'public' AND has_table_privilege('findtheatre_test', format('%I.%I', schemaname, tablename), 'INSERT, UPDATE, DELETE, TRUNCATE')` → 0행(PUBLIC에 준 권한도 함께 걸러짐).
  - 테스트 계정이 소유한 개발 테이블이 없고, `public` 스키마에 `CREATE` 권한이 없다(`has_schema_privilege('findtheatre_test', 'public', 'CREATE')` → false).
- [x] **실제 SQL 실행 확인은 검증용 테이블에만 한다.** 관리자가 개발 DB에 검증용 테이블(예: `perm_check_tmp`)을 만든 뒤, 테스트 계정으로 그 테이블에 `INSERT`·`DROP`을 시도해 권한 오류를 확인하고, 관리자가 검증용 테이블을 지운다. (`CREATE TABLE`도 권한 오류.)
- [x] 테스트 DB 이름을 `_test`로 끝나지 않게 바꾸면(예: `TEST_DB_NAME=findtheatre`) 테스트가 DB에 접속하기 전에 실패하고, 개발 DB에 아무 변경이 없다(보조 장치 확인). (실제 개발 DB 이름으로 확인: 커넥션 풀이 시작되지 않았고 DB 접속 0건.)
- [x] `./gradlew build`가 테스트 DB에 테스트 계정으로만 접속한다(테스트 중 `pg_stat_activity`의 `datname`·`usename` 확인).
- [x] 사후 확인: `./gradlew build` 전후로 개발 DB의 `pg_stat_user_tables`(`n_tup_ins`, `n_tup_upd`, `n_tup_del`)와 `pg_dump --schema-only` 결과가 같다(통계는 몇 초 늦게 반영되므로 잠시 뒤 조회).
- [x] 테스트 DB가 비어 있는 상태(테이블 없음)에서도 `./gradlew build`가 통과한다. (PostGIS 이미지는 `spatial_ref_sys`만 있는 상태.)
- [x] `FindTheatreApplicationTests`와 writer 테스트에 `@ActiveProfiles({"local", "test"})`가 있고, `build.gradle`의 `test` 태스크에 테스트 프로필 속성이 있다.
- [x] `Performance`에 범용 setter가 추가되지 않았다.
- [x] `application-local.yml`에 `app.oauth2.redirect-uri`가 없어도 `contextLoads`가 통과한다(1단계에서 보류한 항목).
- [x] `./gradlew build` 통과(16개 테스트).

## 3단계. 동기화 흐름 (변경분 갱신 + 전체 목록 처리 + 결과 상태)

**목표:** "동기화 방식"의 1·2와 "실행 결과", 실행 시간 한도를 구현한다. 아직 스케줄러와 범위 밖 재검증은 없다.

**변경 파일:** `external/kopis/KopisPerformanceSyncService.java`, `external/kopis/KopisSyncResult.java`(신규), `external/kopis/KopisPerformanceImportRunner.java`. 구현하면서 추가: `KopisSyncRequest.java`(신규, 모드·범위·변경분 기준일·오늘·한도), `KopisSyncDeadline.java`(신규, 시계 주입), `KopisApiThrottle.java`(한도 확인), `KopisTheatreSyncService.java`(극장 생성 호출도 한도를 따르도록 인자 추가). 한도 확인을 스로틀에 둔 이유는 극장 생성 중의 KOPIS 호출까지 빠짐없이 막기 위해서다.

**할 일**

1. `importPerformances(start, end)`를 모드(insert만 / 일일 동기화), 오늘 날짜(조각 계산용), 실행 시간 한도를 받는 동기화 메서드로 바꾼다. 저장은 모두 `KopisPerformanceWriter`를 거친다.
2. 조각 배정(`Math.floorMod(kopisId.hashCode(), 7)` == 오늘 요일 번호)으로 2의 update 대상을 고른다.
3. 한 실행 안에서 처리한 공연 ID를 `Set`으로 기억해 중복을 건너뛴다. 2의 목록에서 본 공연 ID도 모아 둔다(4단계에서 사용).
4. 극장은 지금처럼 `findByKopisId` → 없으면 `KopisTheatreSyncService.createTheatre`(트랜잭션 밖). 기존 극장 정보 갱신은 범위 밖.
5. 실행 시간 한도를 매 KOPIS 호출과 백오프 대기 전에 확인한다.
6. `KopisSyncResult`(상태, 신규/갱신/스킵/실패 건수, 중단 단계·구간·페이지와 사유)를 반환한다. 페이지 상한 판단을 고친다.
   - 조각 재검증은 따로 센다: **오늘 조각 대상**(목록에 나온 기존 공연 중 오늘 조각), **앞 단계에서 이미 처리돼 제외**, **조각 갱신**, **조각 실패**. 끝까지 실행됐다면 `대상 = 제외 + 갱신 + 실패`가 성립해야 한다.
7. 로컬 적재 러너는 "insert만" 모드로 호출만 바꾼다.
8. Mockito 단위 테스트(`AuthServiceTest`와 같은 방식). 시간은 고정 시계를 주입해 테스트한다.

**구현 메모**

- **페이지 상한 판단:** 상한(50) 다음 페이지까지 조회해 보고, 거기에도 데이터가 있을 때만 상한에 걸린 것으로 본다. 그 페이지의 공연은 처리하지 않는다. 추가 호출은 상한 페이지가 가득 찼을 때만 1번 생긴다.
- **조각 대상 집계:** "오늘 조각 대상"은 전체 목록에 나온 공연 중 오늘 조각인 기존 공연이다. 이번 실행의 변경분 갱신에서 저장된 공연도 포함하며, 이는 "제외"로 센다.
- **상세 조회 1회 원칙:** 한 실행에서 상세 조회를 시도한 공연은 실패했더라도 같은 실행 안에서 다시 조회하지 않는다. 다음 실행이 다시 시도한다.
- **결과 건수:** `갱신`은 변경분 갱신과 조각 갱신을 합친 수다. `실패`는 조각 실패를 포함한다.
- **로그:** 로컬 적재(insert만) 모드의 종료·중단 로그 문구는 기존 그대로다. 일일 동기화 모드는 시작 로그, 구간별 조회 로그, 종료 요약(상태, 건수, 조각 재검증 합계, 상한 구간, 중단 위치)을 남긴다. 로그 레벨 정리는 6단계에서 한다.
- **DB 오류 처리:**
  - 공연별 처리 밖에서 난 예외(목록 처리 중 `existsByKopisId` 실패 등)는 `ABORTED`로 정리한다.
  - 공연별 저장 중이라도 DB에 접속할 수 없는 오류(`DataAccessResourceFailureException` — 커넥션 획득 실패 포함, `CannotCreateTransactionException`)는 공연 1건 실패로 세지 않고 `ABORTED`로 멈춘다. 계속하면 모든 공연이 실패하면서 KOPIS 상세 호출만 낭비하기 때문이다.
  - 그 밖의 저장 오류(값 길이 초과 등)는 그 건만 실패로 센다.
- **로컬 적재 러너와의 차이:** 여러 구간에 중복으로 나온 공연을 스킵 건수에 다시 세지 않는다. 지금 러너의 범위(9/15~10/15)는 구간 하나라 결과가 같다.

**진행 상황:** 완료. `./gradlew build`는 Docker 테스트 DB(`DB_PORT=25432`)와 Homebrew 테스트 DB에서 모두 통과했다(리뷰 반영 후 39개 테스트). 주요 테스트는 로직을 일부러 망가뜨렸을 때 실패하는지도 확인했다. 대상은 변경분 처리 공연의 재처리, 예전 페이지 상한 판단, 호출 전 한도 확인 제거, insert만 모드의 조각 재검증 네 가지다. 리뷰 반영 뒤에는 최상위 오류 처리 제거, 저장 중 DB 접속 불가를 1건 실패로 처리, 같은 구간의 상한을 하나로 합침 세 가지를 추가로 확인했다.

**확인 체크리스트**

- [x] 최근 변경된 기존 공연 → 상세 조회 1회 + update(테스트).
- [x] DB에 없는 새 공연(변경분 목록과 전체 목록에 모두 있음) → 상세 조회 **1회만** + insert(테스트).
- [x] 변경되지 않은 기존 공연 중 오늘 조각이 아닌 것 → 상세 조회 없이 스킵(테스트).
- [x] 변경되지 않은 기존 공연 중 오늘 조각인 것 → 상세 조회 + update(테스트).
- [x] 같은 공연 ID는 요일이 같으면 항상 같은 조각이고, 7일 동안 정확히 한 번 조각 대상이 된다(테스트, 공연 ID 1,000개).
- [x] 오늘 조각 대상이면서 변경분 갱신에서 이미 처리된 공연은 다시 조회하지 않고 "제외"로 세며, 나머지 조각 대상은 모두 상세 조회·갱신된다. 결과에서 `대상 = 제외 + 갱신 + 실패`가 성립한다(테스트).
- [x] 같은 공연이 여러 구간에 나와도 상세 조회·update는 1회만 한다(테스트).
- [x] "insert만" 모드는 `afterdate` 조회를 하지 않고, 기존 공연을 한 건도 상세 조회·수정하지 않는다(테스트).
- [x] KOPIS 호출 실패 → `ABORTED`, 중단 단계·구간·페이지가 결과에 담긴다(테스트).
- [x] 실행 시간 한도가 지나면 다음 KOPIS 호출을 시작하지 않고 `ABORTED`(테스트). 스로틀 단위로도 확인했다. 한도가 지나면 호출하지 않고, 재시도 대기가 한도를 넘기면 기다리지 않는다.
- [x] 한도로 중단된 다음 날 실행에서, 중단 전에 처리하지 못한 최근 7일 변경분과 새 공연이 반영된다(테스트).
- [x] 페이지 상한에 걸린 구간 → `PARTIAL`, 해당 단계·구간·페이지가 결과에 담긴다(테스트). 변경분만, 전체 목록만, 같은 구간에서 두 단계 모두 걸린 경우를 각각 확인했다(리뷰 반영).
- [x] 목록 처리 중 DB 조회가 실패하면 예외가 밖으로 나가지 않고 `ABORTED`로 정리되며, 중단 단계·구간·페이지가 결과에 담긴다(테스트, 리뷰 반영).
- [x] 저장 중 DB에 접속할 수 없으면 공연 1건 실패로 세지 않고 `ABORTED`로 멈춘다(테스트).
- [x] 마지막 페이지 번호가 딱 상한이어도 데이터가 끝났으면 상한 경고가 나지 않는다(테스트).
- [x] 공연 1건 저장 실패 → 그 건만 실패 처리, 나머지는 계속, 결과는 `PARTIAL`(테스트).
- [x] 모두 정상 → `SUCCESS`(테스트).
- [x] 로컬 적재 러너의 동작(insert만)이 바뀌지 않았다. insert만 모드 테스트와 코드로 확인했고, 실제 KOPIS 실행은 5단계에서 한다. 차이는 위 구현 메모 참고.
- [x] `./gradlew build` 통과.

## 4단계. 범위 밖으로 옮겨진 공연 재검증

**목표:** "동기화 방식"의 3을 구현하고, 최종 결과 상태를 재검증까지 포함해 확정한다.

**변경 파일:** `performance/PerformanceRepository.java`, `external/kopis/KopisPerformanceSyncService.java`. 구현하면서 추가: `external/kopis/KopisSyncResult.java`(재검증 건수, `RECHECK` 단계, 중단 위치의 공연 ID), `performance/PerformanceRepositoryTest.java`(신규, 겹침 쿼리 DB 테스트)

**할 일**

1. 조회 범위와 기간이 겹치는 공연을 찾는 조회를 추가한다(`startDate <= 범위 끝 AND endDate >= 범위 시작`).
2. 그중 이번 실행의 목록에서 보지 못한 공연을 ID로 상세 재조회 → writer로 갱신. 상세가 없으면 로그만 남긴다.
3. **"일일 동기화" 모드에서만** 실행한다. "insert만" 모드에서는 하지 않는다.
4. 재검증 중 KOPIS 호출 실패·실행 시간 한도는 `ABORTED`, 개별 저장 실패는 `PARTIAL`로 최종 상태에 합산한다. 결과에 재검증 건수를 추가한다.
5. Mockito 단위 테스트.

**구현 메모**

- **대상:** 기간이 조회 범위와 겹치는 DB 공연 중 이번 전체 목록에 없던 공연이다. 이번 실행에서 이미 상세 조회한 공연(변경분 갱신에서 처리)은 빼서, 상세 조회 1회 원칙을 지킨다. 공연 ID 순으로 처리한다.
- **겹침 판단:** `startDate <= 범위 끝 AND endDate >= 범위 시작`이고, 경계일도 겹침으로 본다. 시작일이나 종료일이 비어 있는 공연은 대상이 아니다. KOPIS 목록의 기준과 같은지는 5단계 실제 실행에서 대상 건수로 확인한다.
- **상세가 없을 때:** 로그만 남기고 삭제하지 않는다. 결과에는 `KOPIS에 없음`으로 따로 세며, 실패로 세지 않아 `PARTIAL`이 되지 않는다. 삭제된 공연이면 기간이 범위를 벗어날 때까지 매일 1번씩 다시 조회된다. 공연 삭제는 범위 밖이다.
- **결과:** `recheck`(대상 = 갱신 + KOPIS에 없음 + 실패)를 담는다. 재검증을 하지 않았으면 `null`이다(insert만 모드, 앞 단계 중단, 페이지 상한).
  - 재검증 중 중단되면 `Abort`의 단계는 `RECHECK`이다. 구간과 페이지는 비어 있고, 처리 중이던 공연 ID가 담긴다.
  - 목록 단계에서도 공연 처리 중에 멈췄으면 공연 ID가 담긴다.
- **재검증 실패:** 재검증 실패는 전체 `실패`에도 포함되어 최종 상태에 합산된다.

**진행 상황:** 완료. `./gradlew build`는 Docker와 Homebrew 테스트 DB에서 모두 통과했다(50개 테스트). 뮤테이션으로도 확인했다: 목록에 있던 공연을 재검증, 이번 실행에서 조회한 공연을 재검증, 상한이어도 재검증, insert만 모드에서 재검증, 상세 없음을 실패로 셈, 겹침 경계를 미포함으로 바꿈 — 여섯 경우 모두 해당 테스트가 실패했다.

**확인 체크리스트**

- [x] 범위 안에 있던 공연이 목록에서 빠지면 ID로 재조회해 새 일정으로 갱신된다(테스트).
- [x] 목록에 있던 공연은 재검증 대상이 아니다(테스트).
- [x] 이번 실행의 변경분 갱신에서 이미 조회한 공연은 목록에 없어도 다시 조회하지 않는다(테스트, 추가 항목).
- [x] 기간 겹침 조회가 경계일(범위 시작일에 끝나는 공연, 범위 끝날에 시작하는 공연)을 포함하고, 범위 밖 공연과 기간이 비어 있는 공연은 제외한다(DB 테스트, 추가 항목).
- [x] "insert만" 모드에서는 목록에서 빠진 공연이 있어도 재검증하지 않고 기존 공연을 수정하지 않는다(테스트).
- [x] 1·2가 `ABORTED`이거나 페이지 상한에 걸렸으면 재검증을 하지 않는다(테스트).
- [x] 1·2가 정상이어도 재검증 중 KOPIS 재시도가 소진되면 최종 결과는 `ABORTED`(테스트). 중단 단계 `RECHECK`와 처리 중이던 공연 ID가 결과에 담긴다.
- [x] 1·2가 정상이어도 재검증 중 개별 저장이 실패하면 최종 결과는 `PARTIAL`(테스트).
- [x] 상세 조회 결과가 없으면 삭제하지 않고 로그만 남긴다(테스트 — 저장·삭제 호출 없음, 실패로 세지 않음).
- [x] 재검증 대상 조회(DB)가 실패하면 `RECHECK` 단계에서 `ABORTED`로 정리한다(테스트, 추가 항목).
- [x] `./gradlew build` 통과.

## 5단계. 매일 새벽 스케줄러

**목표:** dev·prod 서버에서 매일 동기화를 실행한다. **이 단계에서 처음으로 실제 KOPIS를 호출해 확인한다.**

**변경 파일:** `external/kopis/KopisSyncScheduler.java`(기존 빈 뼈대 채우기), `config/SchedulingConfig.java`(신규), `src/main/resources/application-dev.yml`. 구현하면서 추가: `KopisSyncSchedulerTest`(범위·기준일·한도), `KopisSyncSchedulerProfileTest`(프로필별 등록 여부)

**할 일**

1. `SchedulingConfig`: `@Configuration @EnableScheduling`.
2. `KopisSyncScheduler`:
   - `@Profile({"dev", "prod"})` — 로컬에서는 빈이 생성되지 않는다.
   - `@Scheduled(cron = "${kopis.sync.cron:0 0 4 * * *}", zone = "Asia/Seoul")` — 기본은 prod 기준 04:00.
   - 오늘 날짜는 `PerformanceStatus.today()`(Asia/Seoul 고정)를 재사용해 "일일 동기화" 모드로 실행한다(범위 오늘-30 ~ 오늘+89, 변경분 기준 오늘-7, 실행 시간 한도 110분).
   - 결과 상태에 따라 로그 레벨을 나눈다(`SUCCESS` info, `PARTIAL` warn, `ABORTED` error).
   - 뼈대에 있던 사용하지 않는 `KopisClient` 필드는 지운다.
3. `application-dev.yml`에 `kopis.sync.cron: "0 0 6 * * *"`(dev 06:00). `chore/docker-local-env`도 이 파일을 고쳐서 머지할 때 작은 충돌이 날 수 있다.
4. 로컬에서 실제 KOPIS로 확인한다.
   - 목록 API를 `afterdate=오늘-7`로 한 번 조회해 **변경분 목록에 실제로 있는 공연 ID 1건**을 고른다.
   - DB에서 그 공연의 `name`을 바꾸고 컬렉션 행을 지운다.
   - `KOPIS_SYNC_CRON='0 */2 * * * *' ./gradlew bootRun --args='--spring.profiles.active=local,dev'`로 cron을 가까운 시각으로 덮어써 띄운다(`--args`는 공백으로 인자를 나누므로 cron은 환경변수로 넘긴다). 첫 실행의 결과 로그를 확인한 뒤 Ctrl+C.

**실제 실행 결과 (2026-09-26, 로컬 Docker `findtheatre` DB)**

- **실행 조건:** `local,dev` 프로필, `ddl-auto=validate`(서버와 같게), cron을 가까운 시각으로 덮어씀.
- **1차 실행(빈 DB에서 시작, 17:12~19:02):**
  - 결과: 110분 한도에 걸려 `ABORTED`. 전체 목록 단계, 09-27~10-27 구간, 10페이지에서 멈췄다.
  - 저장: 공연 3,780건, 극장 995건.
  - KOPIS 차단(`Request Blocked`) 20회: 모두 1회 재시도로 풀렸다.
  - 한도 동작: 마지막 저장(19:02:01.56) 뒤 새 호출 없이 끝났다(19:02:01.80). 스케줄러가 ERROR 로그를 남겼다.
- **2차 실행(서버라면 다음 날 실행, 22:58~23:53, 55분):**
  - 결과: `PARTIAL`. 신규 1,356, 갱신 953, 스킵 2,827, 실패 1.
  - 조각 재검증: 대상 550 = 제외 79 + 갱신 471 + 실패 0.
  - 범위 밖 재검증: 대상 0. 페이지 상한 없음.
  - `PARTIAL`의 원인은 아래 예매처 URL 길이 문제 1건이다.
  - KOPIS 차단 16회: 모두 1회 재시도로 풀렸다.
- **발견한 점:**
  - **빈 DB의 첫 채우기는 한도 110분 안에 끝나지 않는다.** 공연 약 5,100건과 극장 약 1,000건을 채우는 데 실행 2번이 걸렸다. 서버 첫 배포 뒤에는 이틀에 걸쳐 채워진다. 6단계 문서에 적는다.
  - **예매처 URL이 255자를 넘는 공연이 있다(`PF300163`).** `performance_ticketing_sites.url`이 `varchar(255)`라 저장에 실패하고, 매일 `PARTIAL`이 된다. 컬럼을 늘리려면 스키마 변경(번호 SQL)이 필요해 추후 과제로 둔다(범위 밖 참고).
  - **값이 바뀌지 않은 공연은 `updated_at`이 바뀌지 않는다.** 2차 실행에서 기존 공연 953건을 "갱신"했지만, `updated_at`이 바뀐 공연은 일부러 바꿔 둔 1건뿐이다. Hibernate가 실제 변경이 없으면 UPDATE를 하지 않기 때문이다. 결과의 "갱신" 건수는 "상세 조회해 반영한 건수"라는 뜻이다.
  - **예매처 행은 값이 같아도 매번 지웠다가 다시 넣는다.** 2차 실행에서 1,723행이 삭제 후 재삽입됐다(`n_tup_del`). 예매처 컬렉션은 순서 컬럼이 없는 bag이라, 내용을 교체하면 Hibernate가 전체를 다시 쓴다. 소개 이미지는 순서 컬럼이 있어 다시 쓰지 않았다(삭제 0). 결과는 같아서 기능 문제는 아니지만 매일 수천 행의 쓰기가 생긴다.

**진행 상황:** 완료(아래 체크리스트). 결과 상태는 `SUCCESS`가 아니라 `PARTIAL`이며, 원인은 확인된 1건이다(예매처 URL 길이).

**확인 체크리스트**

- [x] `local` 프로필만으로 띄우면 스케줄러 빈이 없고 KOPIS를 호출하지 않는다(앱 컨텍스트 테스트: `local,test`는 스케줄러 빈과 예약 작업이 없고, `local,test,dev`는 `0 0 6 * * *` 작업 1개).
- [x] `local,dev`로 띄우면 시작 로그에 dev 프로필이 표시되고, 설정한 시각에 동기화가 시작된다.
- [x] 결과 상태가 `SUCCESS`이고(아니면 사유 확인), 중단 로그가 없다. → 2차는 `PARTIAL`이다. 사유는 `PF300163` 예매처 URL 길이 초과 1건이고, 중단 로그는 없다.
- [x] 조회 범위가 오늘-30 ~ 오늘+89로 4개 구간에 나뉘어 호출된다(로그: 08-27~09-26, 09-27~10-27, 10-28~11-27, 11-28~12-24).
- [x] 골라둔 공연의 `name`과 컬렉션이 KOPIS 값으로 복구되고, `updated_at`이 갱신됐다. `PF301467`은 변경분 목록에 있고 오늘 조각이 아닌 공연이라, 변경분 단계에서만 복구될 수 있다. 이름, 소개 이미지 4건(순서 포함), 예매처 1건이 원래 값과 같아졌고, `created_at`은 그대로다.
- [x] 로컬 DB에 없던 범위의 공연만 insert됐다. 3,780 → 5,136(+1,356 = 결과의 신규 건수)이고, 이번 실행에 생성된 행도 1,356건이다.
- [x] 조각 재검증 로그에서 `오늘 조각 대상 = 앞 단계에서 제외 + 조각 갱신 + 조각 실패`가 성립하고, 조각 실패가 0건이다(550 = 79 + 471 + 0).
- [x] 첫 실행의 범위 밖 재검증 대상 건수가 소수다. 0건이며, DB에서 기간이 범위와 겹치는 공연 5,136건이 모두 KOPIS 목록에 있었다.
- [x] 실행 시간이 한도(110분)보다 충분히 짧다. 2차 실행은 신규 1,356건을 포함하고도 55분이었다. 빈 DB의 첫 실행은 한도를 넘으므로 위 "발견한 점"을 참고한다.
- [x] 코드 확인: 기본 cron `0 0 4 * * *`, `zone = "Asia/Seoul"`, dev yml은 `0 0 6 * * *`, 실행 시간 한도 110분.
- [x] `./gradlew build` 통과(Docker·Homebrew 테스트 DB, 53개 테스트).

## 6단계. 로그 정리와 문서

**목표:** 서버에서 도는 코드답게 로그를 정리하고, 팀원이 동작을 알 수 있게 문서화한다.

**변경 파일:** `KopisPerformanceSyncService`, `KopisTheatreSyncService`, `KopisApiThrottle`, `docs/kopis-import-guide.md`. 구현하면서 추가: `KopisSyncResult`(목록 건수), `docs/test-db-guide.md`(신규), `README.md`·`docs/local-setup-guide.md`(링크 한 줄씩), 관련 테스트

**할 일**

1. 세 클래스의 `System.out.printf`를 `@Slf4j` 로그(`log.info`/`log.warn`/`log.error`)로 바꾼다. 문구는 유지해 기존 가이드의 로그 설명이 그대로 통하게 한다.
2. `docs/kopis-import-guide.md`에 "개발·운영 서버 매일 동기화" 절을 추가한다: 실행 조건(dev·prod), 시각(prod 04:00·dev 06:00, `kopis.sync.cron`), 범위, 변경분 갱신·요일별 조각 재검증·범위 밖 재검증, 복구 보장 범위, 결과 상태의 뜻, 실행 시간 한도(새 작업을 시작하지 않는 한도이며 종료 시각·실행 겹침은 보장하지 않음), 빈 DB의 첫 실행은 전체 insert라 오래 걸림.
3. DB 테스트 규칙을 문서에 남긴다(가이드 또는 README): DB에 붙는 테스트는 `@ActiveProfiles({"local", "test"})`로 테스트 전용 DB·계정(`findtheatre_test`)만 쓴다, 준비 스크립트 실행 방법(기존 볼륨에도 적용, 여러 번 실행해도 안전, 기존 계정·DB의 권한이 기대와 다르면 멈추며 이때 확인할 것), 접속 환경변수(`DB_HOST`, `DB_PORT`, `TEST_DB_NAME`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD`), 두 겹 보호(계정 권한이 실제 보호, DB 이름 확인은 보조), 같은 PostgreSQL을 공유할 때는 사람마다 테스트 DB 이름을 나눌 것.

**5단계에서 추가된 할 일(개선 1~3)**

4. 가이드에 "빈 DB의 첫 채우기는 이틀에 걸친다(첫날 `ABORTED`는 정상)"를 적는다.
5. 가이드와 결과 주석에 "`갱신`은 상세 조회해 반영한 건수이며, 실제로 바뀐 건수가 아니다"를 적는다.
6. 종료 요약에 `전체 목록에서 본 공연: N건 = DB에 있음 + 없음`을 추가해, 범위의 공연이 모두 들어갔는지 숫자로 확인할 수 있게 한다.

**구현 메모**

- **로그 레벨:**
  - 경고성 로그(재시도, 상한, 건별 실패, 극장 검색)는 WARN이다. 문구 앞의 `경고:`는 가이드와 맞추려고 그대로 두었다.
  - 중단 로그는 ERROR이다. 예상하지 못한 오류는 스택 트레이스를 함께 남긴다.
  - 종료 요약(모든 줄)은 결과 상태에 따라 SUCCESS INFO, PARTIAL WARN, ABORTED ERROR이다. 스케줄러의 최종 한 줄도 같은 기준이다.
- **목록 건수:** 전체 목록에서 본 공연마다 `있음`·`없음`을 확인했을 때만 센다. 확인 전에 실행이 중단됐거나 DB 조회가 실패한 공연은 `미확인`이다. `total = inDb + missing + unknown`이다.
  - 변경분 단계에서 저장에 실패했지만 원래 DB에 있던 공연도 "있음"으로 센다(존재 확인).
  - 존재를 확인한 기존 공연은 조각 재검증이 중단돼도 "있음"이다.
  - `complete`는 전체 목록을 모든 구간에서 끝까지 봤는지다(중단 없음, 전체 목록 단계의 페이지 상한 없음). "모두 들어갔다"는 `complete`이고 `없음`·`미확인`이 0일 때만 말할 수 있다.
  - 리뷰에서 처음 방식(`있음 = 전체 - 없음`)이 중단된 신규 공연을 "있음"으로 센다는 지적을 받아 고쳤다.
- **로컬 적재 로그:** 로컬 적재(insert만) 로그는 기존 종료 줄을 유지하고, 그 아래에 목록 건수 줄을 추가했다.

**진행 상황:** 완료. `./gradlew build`는 Docker·Homebrew 테스트 DB에서 모두 통과했다(리뷰 반영 후 61개 테스트). 뮤테이션으로도 확인했다(PARTIAL 요약을 INFO로, 변경분 실패 공연을 존재 확인 없이 "없음"으로, 새 공연 저장 실패를 "없음"으로 세지 않음 — 세 경우 모두 해당 테스트 실패). 리뷰 반영 뒤 세 가지를 더 확인했다: 예전 방식(`있음 = 전체 - 없음`), 전체 목록 상한을 완료로 봄, dev 컨텍스트에서 mock 제거. 모두 해당 테스트가 실패했다.

**확인 체크리스트**

- [x] KOPIS 관련 코드에 `System.out`이 남아 있지 않다(`src/main/java` 전체에서 0건).
- [x] 결과 상태별 로그 레벨이 계획과 같다. 로그 출력을 잡는 테스트로 서비스 종료 요약과 스케줄러 로그 둘 다 확인했다.
- [x] 로그 문구가 가이드 문서의 설명과 일치한다(가이드에 인용한 문구 16개를 코드와 대조).
- [x] 가이드에 로컬 적재(`kopis-import`)와 서버 매일 동기화가 구분돼 설명돼 있다.
- [x] DB 테스트 규칙(테스트 프로필, 테스트 전용 DB·계정, 준비 스크립트 실행 방법, 접속 환경변수, 두 겹 보호, 공유 시 이름 분리)이 문서에 있다(`docs/test-db-guide.md`, README와 로컬 설정 가이드에서 링크).
- [x] 가이드에 첫 채우기(이틀)와 `갱신` 건수의 뜻이 설명돼 있다(개선 1·2).
- [x] 종료 요약에 목록 건수(있음·없음·미확인, 목록 조회 완료 여부)가 나오고, 저장 실패·변경분 실패·insert만 모드에서 건수가 맞다(테스트, 개선 3).
- [x] 신규 공연 처리 중 중단, DB 존재 확인 실패는 `미확인`으로, 조각 재검증 중 중단된 기존 공연은 `있음`으로 센다. 전체 목록이 페이지 상한에 걸리면 목록 조회 미완료, 변경분만 걸리면 완료로 본다(테스트, 리뷰 반영).
- [x] 가이드가 "모두 들어갔다"의 조건을 목록 조회 완료, 없음 0, 미확인 0으로 설명한다(리뷰 반영).
- [x] dev 프로필 컨텍스트 테스트가 실제 KOPIS를 호출하지 않는다. 동기화 서비스를 mock으로 바꿨고, 스케줄러에 mock이 주입됐는지 작업을 실행하지 않고 확인한다(리뷰 반영, 5단계 테스트 보완).
- [x] `./gradlew build` 통과.

## 7단계(PR 전 보완). KOPIS 오류 응답 처리

**배경:** 6단계 문서 점검에서 확인했다(2026-09-27, 실제 호출 1회씩).

- KOPIS는 오류일 때도 HTTP 200에 `<dbs><db><returncode>코드</returncode><errmsg>메시지</errmsg></db></dbs>`를 돌려준다. 정상 응답에는 `returncode`가 없다.
  - 키가 없거나 잘못됨: `02 SERVICE KEY IS NOT REGISTERED ERROR`
  - 없는 공연 ID의 상세: `04 NODATA ERROR`
- 지금 코드는 이 본문을 "공연 ID가 빈 항목 1건"으로 읽는다.
  - 키 오류면 목록마다 상한(51페이지)까지 헛호출하고, 결과는 원인이 드러나지 않는 `PARTIAL`(페이지 상한 + 실패 1건)로 남는다.
  - 상세가 `04`면 `null`이 아니어서 4단계의 "KOPIS에 없음" 경로가 실제로는 동작하지 않는다. KOPIS에서 삭제된 공연이 매일 저장 실패로 세져 `PARTIAL`을 만든다.

**목표:** 오류 응답을 오류로 인식한다. "데이터 없음"은 없음으로, 그 밖의 오류는 재시도 없이 실행을 멈추고 원인을 결과에 남긴다.

**변경 파일:** `external/kopis/dto/KopisResultItem.java`(신규, `returncode`·`errmsg`를 가진 응답 항목의 공통 부모), 응답 항목 DTO 4개, `external/kopis/KopisClient.java`, `external/kopis/KopisApiErrorException.java`(신규), 테스트, `docs/kopis-import-guide.md`

**할 일**

1. 응답 항목 DTO 4개(공연 목록·상세, 공연시설 목록·상세)가 `returncode`·`errmsg`를 읽게 한다.
2. `KopisClient`에서 결과 코드를 확인한다.
   - `04`(NODATA): 목록은 빈 목록, 상세는 `null`로 돌려준다.
   - 그 밖의 코드: `KopisApiErrorException`을 던진다. 재시도해도 결과가 같으므로 스로틀의 재시도 대상(`RestClientException`)이 아니다. 동기화에서는 공연 1건의 오류가 아니라 실행 중단(`ABORTED`)으로 처리하고, 사유에 코드와 메시지를 남긴다.
3. 테스트: 클라이언트 단위(`MockRestServiceServer`), 동기화 흐름(키 오류, 범위 밖 재검증의 `04`).
4. 가이드의 문제 해결에 키 오류와 "KOPIS에 없음"을 반영한다.
5. 잘못된 키로 로컬 적재를 실행해, 첫 호출에서 멈추고 사유가 로그에 남는지 확인한다. KOPIS 호출은 1회이고, 우리 키의 호출량에는 영향이 없다.

**진행 상황:** 완료. `./gradlew build`는 Docker·Homebrew 테스트 DB에서 모두 통과했다(68개 테스트). 뮤테이션으로도 확인했다: 결과 코드 확인 제거, NODATA를 없음으로 바꾸지 않음, 오류 예외를 일반 예외로 바꿈(공연 1건 실패로 처리됨) — 세 경우 모두 해당 테스트가 실패했다.

**구현 메모**

- `KopisResultItem`(응답 항목의 공통 부모)이 `returncode`·`errmsg`를 읽는다. `00`은 성공으로 본다.
- `KopisApiErrorException`은 `KopisSyncAbortedException`을 상속한다. 그래서 스로틀은 재시도하지 않고(재시도 대상은 `RestClientException`뿐), 동기화는 공연별 `catch`에서 삼키지 않고 실행을 멈춘다.
- 로컬 적재(`kopis-import`)도 같은 클라이언트를 쓰므로 같은 방식으로 멈춘다.

**확인 체크리스트**

- [x] 키 오류(`02`) 응답이면 목록·상세·공연시설 조회 모두 `KopisApiErrorException`이 나고, 스로틀이 재시도하지 않는다(테스트, 실제 KOPIS 응답 본문 사용).
- [x] 동기화가 키 오류로 `ABORTED`로 끝나고, 사유에 코드와 메시지가 남으며, 첫 호출 뒤 더 호출하지 않는다(테스트). 공연 처리 중에 오류가 나도 공연 1건 실패가 아니라 실행 중단이다.
- [x] `04`(NODATA)이면 상세는 `null`, 목록은 빈 목록이다(테스트, 실제 KOPIS 응답 본문 사용).
- [x] 범위 밖 재검증에서 KOPIS에 없는 공연(`04`)은 "KOPIS에 없음"으로 세고 실패로 세지 않는다. 클라이언트가 `04`를 `null`로 바꾸는 것(클라이언트 테스트)과 `null`을 "KOPIS에 없음"으로 세는 것(4단계 테스트)으로 나눠 확인했다.
- [x] 극장 생성 중 공연시설 상세가 `04`면 기존대로 이름만 저장하고, 시설 검색이 `04`면 빈 목록이라 시도·구군을 비운다(`KopisTheatreSyncServiceTest` 신규).
- [x] 정상 응답의 동작은 그대로다(기존 테스트 통과).
- [x] 잘못된 키로 실제 실행하면 첫 호출에서 `ABORTED`로 멈추고 사유가 로그에 남는다. 로컬 적재를 `KOPIS_API_KEY=invalid-key-check`로 Docker DB에 대고 실행했다. KOPIS 호출 1회, 재시도 없음, ERROR 로그에 `returncode=02, errmsg=SERVICE KEY IS NOT REGISTERED ERROR`, DB 변화 없음(공연 5,136건 그대로).
- [x] 가이드에 반영됐다(서버 준비, 문제 해결, "KOPIS에 없음"의 뜻).
- [x] `./gradlew build` 통과.

## 8단계(PR 전 보완). 같은 예매처를 다시 쓰지 않기 (후속 과제 5)

**배경:** 5단계 2차 실행에서, 값이 같은데도 예매처 1,723행이 삭제 후 재삽입됐다.
- `ticketingSites`는 순서 컬럼이 없는 bag이라, 내용을 교체하면 Hibernate가 해당 공연의 예매처를 전부 지우고 다시 넣는다.
- Hibernate의 bag은 `equals`가 인스턴스 비교라서, 단순 `equals`로는 같은 내용인지 알 수 없다.
- 소개 이미지(`@OrderColumn`)는 목록 비교로 차이만 반영돼 다시 쓰지 않았다.

**목표:** 컬렉션 내용이 같으면 교체하지 않는다. 스키마는 바꾸지 않는다.

**변경 파일:** `performance/TicketingSite.java`(값 비교), `performance/Performance.java`(`updateFrom`), 테스트

**할 일**

1. `TicketingSite`에 값 비교(`equals`/`hashCode`: 이름·URL)를 추가한다.
2. `updateFrom`에서 컬렉션 내용이 다를 때만 `clear()` + `addAll()` 한다.
   - 예매처: 순서와 무관하게 내용(같은 값의 개수까지)으로 비교한다. bag은 DB에서 읽는 순서가 보장되지 않기 때문이다.
   - 소개 이미지: 순서까지 비교한다.
3. 테스트
   - 단위 테스트: 같은 내용이면 교체하지 않음, 순서만 다른 예매처는 교체하지 않음, 이미지 순서가 바뀌면 교체함.
   - DB 테스트: 값이 같은 예매처로 update하면 예매처 행이 다시 쓰이지 않는다. PostgreSQL의 행 위치(`ctid`)가 그대로인지로 확인한다.

**진행 상황:** 완료. `./gradlew build`는 Docker·Homebrew 테스트 DB에서 모두 통과했다(73개 테스트). 서버에서 실제로 줄었는지는 "배포 후 확인"의 dev 둘째 날 항목(`n_tup_del`)에서 확인한다.

**확인 체크리스트**

- [x] 값이 같은 예매처로 update하면 예매처 행을 지우거나 다시 넣지 않는다(DB 테스트, `ctid` 비교. 공연 이름은 바꿔 공연 행은 실제로 UPDATE되는 조건). 소개 이미지 행도 그대로다.
- [x] 예매처 순서만 다르면 교체하지 않는다(단위 테스트).
- [x] 예매처 내용이 바뀌면 교체된다(기존 DB 테스트 통과). 같은 예매처의 개수가 달라져도 교체된다(단위 테스트).
- [x] 소개 이미지는 순서가 바뀌면 교체된다(단위 테스트).
- [x] 비교 로직을 일부러 빼면 DB 테스트가 실패한다(한 번 확인하고 되돌림). `TicketingSite`의 값 비교를 빼거나 예매처를 순서까지 비교하게 바꿔도 해당 테스트가 실패했다.
- [x] `./gradlew build` 통과.

## 9단계(PR 전 보완). 서버 시작 시 KOPIS 키 확인

**배경:** 서버에서 KOPIS 키는 공연 데이터를 채우는 유일한 통로다. 그런데 지금은 키가 없거나 틀려도 앱이 정상으로 뜨고, 다음 새벽 실행이 첫 호출에서 `ABORTED`로 끝난 뒤에야 로그로 드러난다. 배포하는 순간에는 아무 신호가 없다. `docs/docker/configuration.md`도 이 키를 "기능 사용 시"(비워도 앱은 뜬다)로 적고 있다.

**결정(2026-09-27):** dev·prod 서버는 시작할 때 키를 확인한다. 키가 없거나 KOPIS가 키 오류를 돌려주면 시작을 실패시키고, KOPIS 장애(네트워크 오류·시간 초과·차단)로는 배포를 막지 않는다. 문서만 고치는 방법과 빈 키만 검사하는 방법도 검토했으나, 둘 다 틀린 키를 배포 시점에 잡지 못해 택하지 않았다. 이 확인은 키만 검사하고 데이터는 넣지 않으므로, 새 서버의 빈 DB 문제(후속 과제 7, DB 복사)와는 별개다.

**목표:** 키 문제(없음·빈 값·틀림)가 배포 시점에 시작 실패로 드러난다. 로컬 실행과 테스트는 KOPIS를 호출하지 않는다.

**변경 파일:** `external/kopis/KopisApiKeyCheck.java`(신규), 테스트, `docs/docker/configuration.md`, `docs/kopis-import-guide.md`

**할 일**

1. `KopisApiKeyCheck`를 만든다.
   - `@Profile({"dev", "prod"})`: 스케줄러와 같은 조건에서만 만들어진다. `local` 프로필 실행과 테스트에는 영향이 없다.
   - `ApplicationRunner`로 구현한다. 여기서 예외가 나면 Spring Boot가 시작을 중단하고 프로세스가 오류로 끝난다(로컬 적재 러너와 같은 방식).
2. 동작
   - 키가 없거나 비어 있으면 KOPIS를 부르지 않고 시작을 실패시킨다. 메시지에 `KOPIS_API_KEY`가 필요하다고 적는다. `.env.example`처럼 `KOPIS_API_KEY=`로 빈 값이 들어 있는 경우도 잡아야 하므로, 설정의 기본값을 없애는 방식이 아니라 코드에서 검사한다.
   - `KopisClient.fetchPerformances`로 오늘 하루치 첫 페이지를 한 번 부른다.
     - `KopisApiErrorException`(키 오류 `02` 등, 7단계): 시작을 실패시킨다. 코드와 메시지를 남긴다.
     - `RestClientException`(네트워크 오류·시간 초과·차단): 경고 로그만 남기고 계속 뜬다. KOPIS 장애로 배포가 막히지 않게 한다.
     - 정상 응답 또는 빈 목록(`04` NODATA): 키가 유효하므로 정보 로그를 남기고 계속 뜬다.
   - 스로틀을 거치지 않고 한 번만 부른다. 스로틀을 거치면 차단 시 재시도 대기(최대 약 31분)만큼 시작이 멈춘다. 최악의 지연은 기존 타임아웃 기준 약 35초(연결 5초 + 응답 30초)다.
3. 테스트
   - 단위 테스트(`KopisClient` mock): 빈 키·키 오류는 예외, 네트워크 오류·정상·빈 목록은 통과. 빈 키일 때는 KOPIS를 부르지 않는다.
   - 프로필 테스트: 확인 빈이 dev에서는 만들어지고 local에서는 만들어지지 않는다.
   - 기존 `KopisSyncSchedulerProfileTest`의 dev 컨텍스트가 시작하면서 실제 KOPIS를 부르지 않도록 `KopisClient`를 `@MockitoBean`으로 바꾼다(5단계 리뷰 P1과 같은 종류의 위험).
4. 문서
   - `configuration.md`: `KOPIS_API_KEY`를 "서버 필수"로 바꾸고, 시작할 때 확인한다는 설명을 넣는다.
   - 적재·동기화 가이드: "서버 준비"와 문제 해결 표에 시작 실패 메시지와 KOPIS 장애 시 경고를 넣는다. 로컬에서 `local,dev`로 서버 동기화를 돌려 볼 때도 키가 필요하다고 적는다.
5. 실제 확인: Docker DB에 대고 `local,dev` 프로필로 띄운다. 잘못된 키면 시작이 실패하고, 올바른 키면 확인 로그를 남기고 정상으로 뜨는지 본다. KOPIS 호출은 각 1회다.

**진행 상황:** 완료. `./gradlew build`는 Docker·Homebrew 테스트 DB에서 모두 통과했다(82개 테스트). 뮤테이션으로도 확인했다: 빈 키 검사 제거, 키 오류를 경고로 처리, 호출 실패를 시작 실패로 처리 — 세 경우 모두 해당 테스트가 실패했다.

**구현 메모**

- `ApplicationRunner`는 `Started FindTheatreApplication` 로그 **다음에** 실행된다. 그래서 키 확인이 실패해도 이 줄은 먼저 찍힌다. 시작 성공 여부는 그 뒤의 `KOPIS 키 확인 완료` 또는 `Application run failed`로 본다(가이드에 적음).
- dev 프로필 컨텍스트 테스트는 `kopis.api-key=test-key`를 주고 `KopisClient`를 mock으로 바꾼다. 테스트 로그에 `KOPIS 키 확인 완료`가 남아, 시작할 때 확인이 실제로 실행되되 mock을 상대로 했음을 확인했다.

**실제 확인 (2026-09-27, Docker DB, `local,dev` 프로필)**

| 키 | KOPIS 호출 | 결과 |
| --- | --- | --- |
| 빈 값 | 0회 | 시작 실패: `KOPIS 키가 없습니다. dev·prod 서버는 매일 동기화를 위해 KOPIS_API_KEY가 필요합니다.` |
| 잘못된 키 | 1회 | 시작 실패: `KOPIS 키 확인 실패. ... returncode=02, errmsg=SERVICE KEY IS NOT REGISTERED ERROR` |
| 올바른 키 | 1회 | `KOPIS 키 확인 완료` 후 정상 실행 |

**확인 체크리스트**

- [x] dev·prod에서 키가 없거나 비어 있으면 KOPIS를 부르지 않고 시작이 실패한다(테스트).
- [x] KOPIS가 키 오류를 돌려주면 시작이 실패하고, 코드와 메시지가 남는다(테스트, 실제 실행).
- [x] 네트워크 오류·시간 초과면 경고만 남기고 앱이 뜬다. 재시도하지 않는다(테스트. 스로틀을 거치지 않고 한 번만 부른다).
- [x] 정상 응답과 빈 목록(`04`)이면 앱이 뜬다(테스트, 실제 실행).
- [x] `local` 프로필과 테스트에서는 확인 빈이 없고 KOPIS를 부르지 않는다. dev 프로필 테스트도 실제 KOPIS를 부르지 않는다(`KopisClient` mock 확인).
- [x] 확인 로직을 일부러 빼면 해당 테스트가 실패한다.
- [x] `configuration.md`와 가이드에 반영됐다.
- [x] `./gradlew build` 통과.

## 10단계(별도 PR). 예매처 URL 길이 (후속 과제 4)

**브랜치:** `fix/ticketing-url-length`(9단계까지의 `feature/kopis-daily-sync`에서 분기. 8단계에서 `TicketingSite`를 고쳐 `main`에서 따면 충돌한다).

**배경:** 5단계 실제 실행에서 `PF300163`이 매일 저장에 실패해 결과가 `PARTIAL`로 남았다. KOPIS 상세를 다시 조회해 보니(2026-09-27) 예매처(세종문화회관) URL이 322자로(응답 XML 원문은 `&amp;` 표기 때문에 358자), `performance_ticketing_sites.url`(`varchar(255)`)을 넘는다.

**KOPIS에서 오는 `varchar(255)` 컬럼 점검** (Docker DB, 공연 5,136건·극장 1,046곳 기준 실제 최대 길이)

| 컬럼 | 최대 길이 | 판단 |
| --- | --- | --- |
| `performance_ticketing_sites.url` | 250 (200자 초과 2건, 255자 초과로 저장 실패 1건) | `TEXT`로 바꾼다 |
| `theatres.website_url` | 183 | `TEXT`로 바꾼다. 극장이 직접 입력하는 주소라 길이를 예측할 수 없고, 넘치면 극장 생성이 실패해 그 극장의 공연이 모두 저장되지 않는다 |
| `performances.poster_url`, `performance_intro_images.image_url` | 70, 79 | 그대로. KOPIS가 만드는 일정한 형식의 경로다 |
| 이름·코드 값(공연명 86, 극장명 37, 주소 46, 예매처명 21, 연령·장르·상태·지역·시도·구군·전화 13 이하) | 86 이하 | 그대로 |

**목표:** 긴 URL도 저장된다. 이미 스키마가 있는 DB(팀원 로컬 DB)는 스크립트 하나로 맞춘다.

**변경 파일:** `performance/TicketingSite.java`, `theatre/Theatre.java`, `docs/sql/kopis_url_columns_text.sql`(신규), 테스트, `docs/docker/03-schema-plan.md`, `docs/kopis-import-guide.md`

**할 일**

1. 두 필드에 `@Column(columnDefinition = "TEXT")`를 붙인다(`Performance`의 `synopsis` 등과 같은 방식).
2. 이미 스키마가 있는 DB용 스크립트 `docs/sql/kopis_url_columns_text.sql`
   - `ALTER TABLE ... ALTER COLUMN ... TYPE text` 두 줄. PostgreSQL에서 `varchar`→`text`는 테이블을 다시 쓰지 않고, 여러 번 적용해도 결과가 같다.
   - 로컬 `ddl-auto: update`는 기존 컬럼의 타입을 바꾸지 않으므로, 팀원 로컬 DB에도 이 스크립트가 필요하다.
   - 03의 적용 규칙(`ON_ERROR_STOP`, `--single-transaction`, 스크립트 안에 `BEGIN`/`COMMIT` 없음)을 따른다.
   - 서버 DB는 아직 없다. 03의 `000_schema.sql`을 이 변경 뒤에 엔티티에서 뽑으면 `TEXT`가 이미 들어 있으므로 서버에는 적용할 필요가 없다. `wishlists.sql`처럼 기존 DB를 위한 스크립트로 둔다.
3. 테스트: 322자 예매처 URL과 긴 극장 웹사이트 URL이 저장되는지 테스트 DB에서 확인한다.
4. Docker DB에 스크립트를 적용하고(적용 전 백업), 컬럼 타입이 `text`인지 확인한 뒤 앱을 `ddl-auto: validate`로 띄운다.
5. 실제 확인: Docker DB에 대고 서버 동기화를 한 번 돌려 `PF300163`이 저장되고 결과가 `SUCCESS`인지 본다. KOPIS를 많이 호출하므로(오늘 요일 조각 재확인 포함, 수백~천여 회) 별도로 진행한다.
6. 문서: 가이드의 "알려진 문제"를 지우고 스크립트 적용 방법을 적는다. 03 계획에 이 스크립트를 기존 DB용으로 적는다.

**진행 상황:** 완료. `./gradlew build`는 Docker·Homebrew 테스트 DB에서 모두 통과했다(83개 테스트). 뮤테이션: 두 컬럼 각각 `TEXT` 지정을 빼면 새 테스트가 `value too long for type character varying(255)`로 실패했다.

**구현 메모**

- **`ddl-auto: validate`는 이 차이를 잡지 않는다.** 스크립트를 적용하기 전의 Docker DB(`varchar(255)`)에서도 앱이 `validate`로 정상 시작했다. Hibernate가 `varchar`와 `text`를 같은 문자열 타입으로 보고 길이를 비교하지 않기 때문이다. 그래서 스크립트 적용 여부는 앱 시작이 아니라 `information_schema.columns`로 확인한다(가이드·03 계획·"배포 후 확인"에 반영).
- Docker DB 적용(2026-09-27): 적용 전 전체 백업(`pg_dump -Fc`, 개인 `.local/`에 보관) → 스크립트 2회 적용, 둘 다 종료 코드 0 → 두 컬럼 `text` 확인, 예매처 8,779행·극장 1,046곳 그대로.
- URL 길이는 처음에 KOPIS 응답 XML 원문으로 재서 358자로 잘못 적었다(`&`가 `&amp;`로 표기됨). 실제 저장된 값은 322자다.

**실제 동기화 (2026-09-27, Docker DB, `local,dev` 프로필, cron을 가까운 시각으로 덮어씀)**

- 1차(04:02): `ABORTED`. KOPIS 문제가 아니라 **Mac이 실행 중 유휴 잠자기에 들어갔다**(04:13부터 약 16분 간격으로 Hikari "clock leap" 경고 6회). 실행 시간 한도는 벽시계 기준이라 잠든 동안에도 흘러 05:53에 한도로 멈췄다. 실제로 일한 시간은 약 16분이고, 로그의 "소요: 16분"도 잠든 시간이 빠진 값이다. 변경분 단계 도중 중단, 갱신 319건, 실패 0건. 서버에서는 생기지 않는 문제지만, 로컬에서 오래 돌리는 확인은 잠자기를 막아야 한다(가이드에 적음). 시작 직후 11분 동안 차단 재시도가 10번 있었다(대부분 60초 대기 한 번으로 풀림). 시작 시 키 확인도 차단에 걸려 경고만 남기고 계속 떴다(9단계의 KOPIS 장애 경로가 실제로 동작함).
- 2차(10:50, `caffeinate`로 잠자기 방지): **`SUCCESS`, 22분.** 신규 31, 갱신 1,162, 스킵 3,919, 실패 0. `전체 목록에서 본 공연: 5,112건 = DB에 있음 5,112 + 없음 0 + 미확인 0 (목록 조회: 끝까지 완료)`. 오늘 조각 747건 = 앞 단계에서 제외 66 + 조각 갱신 681 + 실패 0. 범위 밖 재검증 대상 0건. 차단 재시도 2번.
- `PF300163`이 저장됐다(예매처 URL 322자). 실행 후 공연 5,167건, 극장 1,050곳, 예매처 8,846행.

**확인 체크리스트**

- [x] 322자 예매처 URL과 긴 극장 웹사이트 URL이 저장된다(테스트 DB).
- [x] 스크립트를 적용한 Docker DB에서 두 컬럼이 `text`이고, 앱이 `ddl-auto: validate`로 뜬다(적용 전에도 떴으므로 컬럼 타입 조회로 확인).
- [x] 스크립트를 두 번 적용해도 오류가 없다.
- [x] 컬럼 타입을 되돌리면 해당 테스트가 실패한다(두 컬럼 각각).
- [x] 실제 동기화에서 `PF300163`이 저장되고, 결과가 `SUCCESS`, `목록 조회: 끝까지 완료`, `없음`·`미확인` 0건이다(2차 실행).
- [x] 가이드와 03 계획에 반영됐다.
- [x] `./gradlew build` 통과.

## 배포 후 확인

5단계는 로컬 Docker DB에서만 확인했다. 서버에 배포한 뒤 아래를 확인한다. 결과는 날짜와 함께 이 절에 기록한다.

**배포 전**

- [x] 첫 서버 DB는 로컬 Docker DB의 공연·극장 데이터를 복사해 채웠다(후속 과제 7). 복사했다면 아래 "dev 첫 실행"도 "둘째 날" 기준으로 본다. → dev 서버에 2026-09-27 복사함(극장 1,050, 공연 5,167. `docs/docker/04-dev-server-plan.md` 4단계). dev 첫 실행은 "둘째 날" 기준으로 본다.
- [ ] dev·prod 서버에 `KOPIS_API_KEY`(`kopis.api-key`)가 설정돼 있다. 없거나 틀리면 시작이 실패한다(9단계). 배포 후 시작 로그에 키 확인 결과가 정상으로 남았는지 본다. KOPIS 장애로 확인을 못 했다는 경고가 있으면 첫 새벽 실행 결과로 확인한다. → dev: 시작 로그에 `KOPIS 키 확인 완료`(2026-09-27). prod 남음.
- [ ] 서버가 `dev`/`prod` 프로필로 실행된다(스케줄러는 이 프로필에서만 등록). → dev: `dev` 프로필로 실행, 06:00에 스케줄러가 동작함(2026-09-28). prod 남음.
- [ ] 배포 시각이 새벽 실행 시간(prod 04:00~, dev 06:00~)과 겹치지 않는다. → dev: 2026-09-27 오후에 배포함. prod 남음.
- [x] 서버 설정 문서(`docs/docker/configuration.md`)에 `KOPIS_API_KEY`가 서버 필수 값으로 적혀 있다(9단계에서 수정).

**dev 첫 실행 (06:00)**

- [x] 시작 로그의 범위가 오늘-30 ~ 오늘+89다. → 2026-09-28: `2026-08-29~2026-12-26`, 변경분 기준 `2026-09-21 이후`.
- [x] 빈 DB라면 실행 시간 한도로 `ABORTED`인 것이 정상이다. 중단 위치와 그때까지의 건수를 기록한다. 이미 데이터가 있다면 아래 "둘째 날" 기준으로 본다. → 해당 없음. 데이터를 복사해 두었으므로 첫 실행(2026-09-28)을 "둘째 날" 기준으로 봤다.

**dev 둘째 날** (2026-09-28 06:00 실행으로 확인)

- [x] 상태가 `SUCCESS`, 또는 알려진 실패(예매처 URL 길이, 후속 과제 4)만 있는 `PARTIAL`이다. → `SUCCESS`. 신규 12, 갱신 1,112, 스킵 3,928, 실패 0. 공연 5,167 → 5,179건. 로그에 ERROR 없음.
- [x] `전체 목록에서 본 공연` 줄이 `목록 조회: 끝까지 완료`이고, `미확인` 0건, `없음`은 알려진 실패 수와 같다. → 5,052건 = DB에 있음 5,052 + 없음 0 + 미확인 0, 끝까지 완료.
- [x] 조각 재검증 합계가 맞고 조각 실패가 0건이다. → 대상 698 = 제외 71 + 갱신 627 + 실패 0.
- [x] 범위 밖 재검증 대상이 소수이고, `KOPIS에 없음`이 있다면 그 공연들이 실제로 KOPIS에서 없어진 것인지 몇 건 확인한다. → 9/28 대상 0건. 9/29 대상 3건이 모두 `KOPIS에 없음`이었고, 상세 API로 다시 조회해 셋 다 `returncode=04 NODATA`임을 확인했다(`PF299645`·`PF299801`은 9월에 끝난 공연, `PF300386` 알라딘 [부산]은 11/22 예정 공연). 알라딘 [부산]은 `PF301862`(11/21~11/22, 신세계 문화홀)로 다시 등록돼 있어, 지우지 않고 남긴 옛 공연과 중복될 수 있다(후속 과제 8).
- [x] 소요 시간이 110분보다 충분히 짧다. → 47분. 그중 약 30분은 차단 재시도 대기다(아래 관찰 표).
- [x] 예매처 행을 다시 쓰지 않는다(8단계 효과). `pg_stat_user_tables`의 `performance_ticketing_sites.n_tup_del` 증가분이 실제로 예매처가 바뀐 공연 수준이다. → `n_tup_del` 0. 실행 후 `performances.n_tup_upd`는 18이다(동기화의 "갱신"은 상세를 반영한 건수이고, 값이 실제로 바뀐 행만 UPDATE된다).

**며칠간 관찰 (후속 과제 6의 근거)**

- [ ] 날마다 결과 상태, 소요 시간, 차단 재시도 횟수(`경고: KOPIS 호출 실패(시도 N/5)` 로그 수)를 기록한다.

| 날짜 | 서버 | 상태 | 소요 | 차단 재시도 | 재시도 대기 합계 | 비고 |
| --- | --- | --- | --- | --- | --- | --- |
| 2026-09-28 | dev | `SUCCESS` | 47분 | 28회(1회차 26, 2회차 2). 모두 `400 Request Blocked`이고 재시도로 풀림 | 약 30분 | 첫 서버 실행. 신규 12, 갱신 1,112 |
| 2026-09-29 | dev | `SUCCESS` | 35분 | 19회 | 20분 | 신규 187, 갱신 950, 스킵 3,914, 실패 0. 목록 5,051건 끝까지 완료(없음·미확인 0). 조각 708 = 제외 75 + 갱신 633. 범위 밖 3건 모두 `KOPIS에 없음`. 공연 5,179 → 5,366, 극장 1,050 → 1,065. 예매처 행 삭제 108, 공연 UPDATE 87(`pg_stat_user_tables` 누적값의 전날 대비). 신규가 전날(12)보다 많은 원인은 확인하지 않았다(목록 크기는 비슷). 그날 오전 로그로 기록했다 |
| 2026-09-30 | dev | 알 수 없음 | - | - | - | 확인 전에 배포로 앱 컨테이너가 새로 만들어져 로그가 없다. 이날 새로 생긴 공연이 136건이라 실행은 됐다 |
| 2026-10-01 | dev | `SUCCESS` | 23분 | 7회 | - | 신규 108, 갱신 1,117, 실패 0. 목록 5,100건 끝까지 완료·미확인 0, 조각 732건 실패 0. 범위 밖 재검증 7건이 모두 `KOPIS에 없음`(삭제하지 않음). 10/2에 상세 API로 다시 조회해 7건 모두 `returncode=04 NODATA`임을 확인했다(같은 키로 있는 공연은 정상 조회). 7건 중 3건(`PF299645`·`PF299801`·`PF300386`)은 9/29에도 나온 공연이고, 5건은 9월에 끝났고 2건은 예정 상태다. 찜은 모두 0건. 재등록 중복은 알라딘 [부산] `PF300386` → `PF301862`(9/29 기록) 1건이고, 재등록으로 추정되는 것이 1건 더 있다: 9/18 공연 `PF299801`과 같은 이름·같은 공연장의 10/5 공연 `PF301775`. 취소·일정 변경 여부는 확인하지 않았다. DB의 `state` 컬럼은 삭제된 뒤로 갱신되지 않아 `PF298704`(10/1 종료)가 "공연예정"으로 남지만, API 응답과 상태 필터는 날짜로 계산하므로(`PerformanceStatus.of`, `PerformanceSpecification.statusPredicate`) 사용자에게는 영향이 없다 |
| 2026-10-02 | dev | `SUCCESS` | 56분 | 38회 | - | 신규 95, 갱신 1,203, 스킵 3,872, 실패 0. 목록 5,170건 = DB에 있음 5,170(없음 0). 조각 대상 708건(앞 단계 제외 101). 범위 밖 재검증 9건이 모두 `KOPIS에 없음`: 10/1의 7건 + `PF301469`·`PF301545`(상세 API로 다시 조회해 둘 다 `NODATA` 확인). 차단 재시도가 늘어 소요가 전날(23분)의 두 배 남짓 |

앱 로그는 배포로 컨테이너를 새로 만들 때마다 사라져 날짜별 결과가 남지 않는다. 결과를 남기는 방법은 dev 서버 계획 7단계(동기화 신호)에서 함께 정한다.

**prod**

- [ ] 04:00 실행을 dev와 같은 기준으로 확인한다.
- [ ] prod 실행이 dev 06:00 시작 전에 끝난다(겹쳐도 데이터 충돌은 없지만 KOPIS 호출량이 합쳐진다).

**예매처 URL 길이 수정(후속 과제 4) 배포 후**

- [ ] 서버 DB의 두 URL 컬럼이 `text`다. `000_schema.sql`(03)이 10단계 뒤에 엔티티에서 뽑혔다면 이미 `text`다. 그 전에 만든 DB라면 `docs/sql/kopis_url_columns_text.sql`을 먼저 적용한다. **`ddl-auto: validate`는 `varchar(255)`와 `text`의 차이를 잡지 않아 적용하지 않아도 앱이 뜨므로**, `information_schema.columns`로 직접 확인한다.
- [ ] 다음 실행이 `SUCCESS`이고 `목록 조회: 끝까지 완료`, `없음`·`미확인` 0건이다. 이때 비로소 "범위의 모든 공연이 정상 반영된다"고 판단한다.

---

## 후속 과제 (5단계 실제 실행에서 발견)

| # | 과제 | 영향 | 해결 방향 | 스키마 변경 |
| --- | --- | --- | --- | --- |
| 4 | 예매처 URL이 255자를 넘는 공연이 저장에 실패한다(`PF300163`) | 매일 `PARTIAL`이 남아 진짜 실패를 가린다. 해당 공연이 서비스에 안 나온다. 이 문제가 풀리기 전에는 "모든 데이터가 정상 반영된다"고 말할 수 없다. | → 10단계로 진행한다(별도 브랜치·PR `fix/ticketing-url-length`). 서버 DB가 아직 없어, `000_schema.sql`을 이 변경 뒤에 만들면 서버에 따로 적용할 SQL이 없다. | 있음 |
| 5 | 예매처 행을 값이 같아도 매번 지웠다가 다시 넣는다(2차 실행에서 1,723행) | 기능 문제는 없지만 매일 수천 행을 불필요하게 쓴다. | → 8단계로 진행한다(이 브랜치, PR 전). | 없음 |
| 6 | KOPIS 차단이 수백 회 호출마다 걸려 실행 시간의 상당 부분을 기다리며 보낸다 | 첫 채우기가 한도를 넘는 원인 중 하나다. | 서버에서 며칠 돌린 로그(차단 횟수, 소요 시간)를 보고 스로틀 수치를 조정한다. | 없음 |
| 7 | 새 서버의 빈 DB는 새벽 실행을 기다려야 하고, 다 채우는 데 이틀쯤 걸린다 | 클라우드 서버가 새벽 실행 시각 뒤에 올라가면 하루를 더 기다린다. 그동안 서비스에 공연이 없다. | **결정(2026-09-27): 첫 서버는 이미 채워진 로컬 Docker DB에서 복사한다.** 서버 스키마를 만든 뒤 `theatres`, `performances`, `performance_intro_images`, `performance_ticketing_sites`의 데이터만 복원하고(계정·찜 테이블 제외), 복원 전에 컬럼이 같은지 비교한다. 이후는 매일 동기화가 따라잡는다. 절차는 개발 서버 배포(`docs/docker/04-dev-server-plan.md`) 때 정리한다. 자동 첫 적재 기능은 필요해지면 다시 검토한다. | 없음 |
| 8 | KOPIS에서 삭제된 공연이 DB에 남는다. 다시 등록되면 새 ID로 들어와 같은 공연이 두 건이 된다(2026-09-29 실제 발생: 알라딘 [부산] `PF300386` 삭제 → `PF301862` 재등록. 2026-10-01 추정 사례: `PF299801`(9/18) 삭제, 같은 이름·공연장의 `PF301775`(10/5)가 있음. 같은 공연의 재등록인지는 확인하지 않음) | 사용자 화면에 같은 공연이 두 번 보일 수 있다. 끝난 공연이면 영향이 작다. 일정이 바뀌어 다시 등록된 경우라면 옛 날짜의 공연이 "공연완료"로 남아, 열리지 않은 공연이 끝난 것처럼 보일 수 있다. | 정할 것: 삭제 표시 컬럼으로 숨김(스키마 변경), 바로 삭제(찜도 함께 삭제됨), 조회에서 제외 중 선택. 지금은 "범위 밖"의 공연 삭제 항목으로, 재검증은 로그만 남긴다. | 선택에 따라 |

## 범위 밖

- KOPIS에서 사라지거나 취소된 공연 삭제(재검증에서 상세가 없으면 로그만 남김) → 재등록으로 중복이 실제로 생겨 후속 과제 8로 올렸다(2026-09-29).
- 기존 극장 정보(주소 등) 주기적 갱신
- 실패 알림(Slack 등) — 지금은 로그만
- 관리자용 수동 실행 API
- CI의 테스트 DB 구성 — CI를 도입할 때 Testcontainers나 CI 전용 PostgreSQL 서비스로 따로 정한다. 로컬과 같은 방식일 필요는 없다(로컬은 각자 쓰는 PostgreSQL에 테스트 DB를 두는 지금 방식을 유지한다. Testcontainers는 Docker API와 컨테이너의 임의 포트에 모두 접근할 수 있어야 해서, Docker를 다른 기기에서 돌리는 환경에서는 추가 설정이 필요하다).
