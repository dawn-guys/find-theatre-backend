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
   - 서버별로 어디까지 적용했는지 기록한다(이 README의 표 또는 DB의 기록용 테이블).
   - 기존 `wishlists.sql`은 이미 스키마가 있는 DB를 위한 이력으로 남기고, 빈 DB에는 `000_schema.sql`만 적용한다고 명시한다.
4. **운영 배포 전에 Flyway 도입 여부를 다시 결정한다(05의 결정 3).** 수동 번호 스크립트는 적용 이력을 사람이 관리해야 하므로, 운영 DB가 생기기 전에 판단하는 것이 가장 싸다. 운영 이후 도입하더라도 기존 DB에 baseline 기능으로 붙일 수 있다.

## 진행 상황

**상태: 미착수.** 01 이후 02와 병행할 수 있다.

## 확인 체크리스트

- [ ] 새 볼륨에서 `000_schema.sql`을 적용한 뒤 앱을 `ddl-auto: validate`로 띄우면 오류 없이 시작된다.
- [ ] 스크립트에 PostGIS 확장 생성이 포함돼 있고, PostGIS를 쓰는 API가 동작한다.
- [ ] 스크립트에 소유자·권한 구문이 없어 다른 DB 계정으로도 적용된다.
- [ ] 엔티티를 바꾸는 PR에는 번호 붙인 스크립트를 함께 넣는다는 규칙이 PR 템플릿이나 `docs/sql/README.md`에 있다.
