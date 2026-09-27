# 03. 서버용 스키마 스크립트

## 목표

개발·운영 서버는 `ddl-auto: validate`로 실행하므로, 빈 DB에 테이블을 만드는 스크립트가 필요하다. 지금 `docs/sql`에는 `users`·`performances` 테이블이 이미 있다고 가정하는 `wishlists.sql`만 있어서 빈 DB를 준비할 수 없다.

스키마는 거의 확정돼 있다(엔티티 `User`, `Theatre`, `Performance`, `Wishlist`, 마지막 스키마 변경은 2026-09-21 카카오 로그인). 그래서 마이그레이션 도구 없이 **전체 스키마 스크립트 1개 + 번호 붙인 변경 스크립트**로 관리한다.

**변경 파일:** `docs/sql/000_schema.sql`(신규), `docs/sql/README.md`(신규, 적용 규칙과 기록).

## 할 일

1. **빈 DB에서 스키마를 뽑는다.** 오래 쓴 개인 로컬 DB에서 뽑지 않는다. `ddl-auto: update`는 기존 테이블에 나중에 추가된 제약조건(카카오 로그인의 동시성 제약 등)을 반영하지 못했을 수 있다.
   - Compose 스택과 별개인 **임시 컨테이너**를 쓴다. Compose의 프로젝트 이름만 바꿔서는 병행 실행할 수 없다. 02에서 `container_name`을 고정하고 공개 포트도 같게 두기 때문에, 기존 스택과 이름·포트가 충돌한다.
   - 예: `docker run -d --name findtheatre-schema-tmp --platform linux/amd64 -p 127.0.0.1:35432:5432 -e POSTGRES_DB=... -e POSTGRES_USER=... -e POSTGRES_PASSWORD=... postgis/postgis:18-3.6`. 볼륨을 지정하지 않아 기존 `pgdata`와 섞이지 않는다.
   - 앱을 local 프로필과 `DB_PORT=35432`(DB 이름·계정도 임시 컨테이너 값)로 한 번 띄워 테이블을 만든 뒤 종료한다. Valkey는 기존 스택의 것을 그대로 쓴다.
   - `docker exec findtheatre-schema-tmp pg_dump --schema-only --no-owner --no-privileges -U ... -d ...`로 스키마를 뽑아 `000_schema.sql`로 정리한다.
   - 끝나면 `docker rm -f -v findtheatre-schema-tmp`로 임시 컨테이너와 익명 볼륨을 지운다. 기존 스택과 데이터는 건드리지 않는다.
2. **스크립트 첫 줄에 `CREATE EXTENSION IF NOT EXISTS postgis;`를 넣는다.** PR #34의 거리 계산이 `ST_MakePoint` 등 PostGIS 함수를 쓴다.
3. **적용 규칙을 `docs/sql/README.md`에 적는다.**
   - 이후 스키마 변경은 `001_...sql`처럼 번호를 붙여 추가하고, 엔티티 변경 PR에 함께 넣는다.
   - 적용 순서는 로컬 확인 → 개발 서버 → 운영 서버. 적용 전에 해당 DB를 백업한다.
   - **실패하면 멈추고 되돌리는 방식으로만 적용한다.** `psql`은 기본적으로 SQL 오류가 나도 다음 문장을 계속 실행하므로, 일부만 적용된 DB를 완료로 기록할 수 있다.
     - 적용 명령: `psql -v ON_ERROR_STOP=1 --single-transaction -U <계정> -d <DB명> -f <파일>`. 첫 오류에서 멈추고 전체를 롤백하며, 종료 코드가 0이 아니다.
     - Docker DB라면 파일을 컨테이너에 복사한 뒤(`docker compose cp`) `docker compose exec`로 같은 옵션을 붙여 실행한다.
     - 스크립트 안에 `BEGIN`/`COMMIT`을 넣지 않는다. 넣으면 `--single-transaction`의 트랜잭션이 중간에 커밋된다.
     - 트랜잭션 안에서 실행할 수 없는 문장(`CREATE INDEX CONCURRENTLY` 등)은 별도 번호 스크립트로 분리하고, 그 스크립트만 `--single-transaction` 없이 `ON_ERROR_STOP`만 붙여 적용한다. README에 해당 스크립트임을 표시한다.
   - 서버별로 어디까지 적용했는지 기록한다(이 README의 표 또는 DB의 기록용 테이블). **종료 코드 0을 확인한 뒤에만** 기록한다.
   - 기존 `wishlists.sql`, `kopis_url_columns_text.sql`(URL 컬럼 `text` 확장, 2026-09)은 이미 스키마가 있는 DB를 위한 이력으로 남기고, 빈 DB에는 `000_schema.sql`만 적용한다고 명시한다. `000_schema.sql`은 URL 컬럼 확장 뒤의 엔티티에서 뽑아야 한다.
   - `ddl-auto: validate`는 컬럼 길이(`varchar(255)`와 `text`의 차이)를 검사하지 않는다. 적용 여부는 앱 시작이 아니라 `information_schema.columns`로 확인한다.
4. **운영 배포 전에 Flyway 도입 여부를 다시 결정한다(05의 결정 3).** 수동 번호 스크립트는 적용 이력을 사람이 관리해야 하므로, 운영 DB가 생기기 전에 판단하는 것이 가장 싸다. 운영 이후 도입하더라도 기존 DB에 baseline 기능으로 붙일 수 있다.

## 진행 상황

**상태: 완료(2026-09-27, 브랜치 `chore/server-schema-script`).** `main` 36d3baa(KOPIS 매일 동기화 #41, URL 컬럼 `text` 확장 #44 포함)의 엔티티에서 뽑았다.

**계획과 달라진 점**

- **임시 컨테이너 대신 기존 PostGIS 컨테이너 안의 빈 임시 DB를 썼다.** Docker를 다른 기기에서 돌리는 환경이라, 새 컨테이너의 포트는 따로 터널을 열어야 했다. 같은 이미지·버전의 빈 DB라 "오래 쓴 DB에서 뽑지 않는다"는 원칙은 그대로이고, 기존 `findtheatre` DB는 건드리지 않았다. 확인이 끝난 뒤 임시 DB와 임시 계정은 모두 지웠다.
- **덤프를 손으로 고친 곳이 있다**(파일 첫머리에 적음). PostGIS 확장 생성 추가, 덤프마다 바뀌는 `\restrict` 줄과 PostgreSQL 17+ 전용 `transaction_timeout` 설정 제거, 그리고 `wishlists`의 두 외래키에 `ON DELETE CASCADE` 추가.

**확인하며 알게 된 것**

- **찜 외래키의 `ON DELETE CASCADE`가 엔티티에는 없다.** `wishlists.sql`에는 있고, 회원 탈퇴(`UserService.deleteUser`)는 찜을 따로 지우지 않고 사용자를 삭제하므로 이 설정에 기대고 있다. 엔티티에서 그대로 뽑으면 빠져서, 찜이 있는 사용자는 탈퇴할 때 외래키 오류가 난다. 그래서 `000_schema.sql`은 `wishlists.sql`에 맞췄다. 엔티티(`Wishlist`)에 `@OnDelete`를 붙이는 근본 해결과, `ddl-auto`로 테이블을 만든 로컬 DB의 같은 문제는 찜 담당과 따로 정한다.
- **`ddl-auto: validate`가 잡지 않는 차이가 많다.** 컬럼 길이, 외래키의 `ON DELETE`, PostGIS 확장이 빠져도 앱은 정상으로 뜬다. 확장이 없는 DB에서는 지도 API가 `type "geography" does not exist`로 500을 냈다. `docs/sql/README.md`에 확인 쿼리를 적었다.

## 확인 체크리스트

- [x] 새 볼륨에서 `000_schema.sql`을 적용한 뒤 앱을 `ddl-auto: validate`로 띄우면 오류 없이 시작된다. (빈 DB에 적용, 종료 코드 0. 테이블 6개와 PostGIS 3.6.4)
- [x] 스크립트에 PostGIS 확장 생성이 포함돼 있고, PostGIS를 쓰는 API가 동작한다. (`GET /api/theatres`에 사용자 위치를 넘겨 `ST_Distance` 정렬 쿼리 실행, HTTP 200. 확장 줄만 뺀 스크립트로는 같은 호출이 500)
- [x] 스크립트에 소유자·권한 구문이 없어 다른 DB 계정으로도 적용된다. (superuser가 아닌 계정 소유 DB에 적용, 종료 코드 0, 테이블 6개 모두 그 계정 소유. PostGIS 확장은 관리자가 먼저 만들어 둠)
- [x] 일부러 오류를 넣은 스크립트를 적용 명령으로 실행하면, 종료 코드가 0이 아니고 DB에 아무 변경도 남지 않는다. (맨 끝에 `SELECT 1/0` 추가, 종료 코드 3, 테이블 0개·PostGIS 확장도 롤백. 테이블이 이미 있는 DB에 다시 적용해도 첫 문장에서 멈추고 롤백)
- [x] 엔티티를 바꾸는 PR에는 번호 붙인 스크립트를 함께 넣는다는 규칙이 PR 템플릿이나 `docs/sql/README.md`에 있다. (`docs/sql/README.md`)
