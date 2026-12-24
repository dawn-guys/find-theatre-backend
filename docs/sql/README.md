# DB 스키마 스크립트

개발·운영 서버는 `ddl-auto: validate`로 실행하므로 앱이 테이블을 만들거나 바꾸지 않는다. 서버 DB의 스키마는 이 폴더의 스크립트로 만들고 바꾼다. 로컬은 `local` 프로필의 `ddl-auto: update`가 테이블을 만들지만, 기존 컬럼의 타입이나 제약은 바꾸지 않으므로 변경 스크립트가 필요할 때가 있다.

## 파일

| 파일 | 대상 | 설명 |
| --- | --- | --- |
| `000_schema.sql` | **빈 DB** | 전체 스키마. 새 서버 DB는 이것부터 적용한다. 만든 방법과 덤프에서 손으로 바꾼 곳은 파일 첫머리에 있다. |
| `001_wishlist_indexes.sql` | 000을 적용한 DB | 찜 목록·캘린더 정렬용 `wishlists (user_id, created_at)`, 공연 기간 필터용 `performances (start_date, end_date)` 인덱스(2026-09). |
| `002_notifications.sql` | 000을 적용한 DB | 알림함 `notifications` 테이블과 최신순 조회 인덱스, 사용자별 알림 설정 `notification_settings` 테이블을 추가한다. |
| `003_device_tokens.sql` | 002를 적용한 DB | 웹 푸시 기기 토큰 `device_tokens` 테이블과 사용자별 조회 인덱스를 추가한다. |
| `004_performance_search_index.sql` | 000을 적용한 DB | 공연 검색용 `performances (start_date, id, end_date, name, genre, theatre_id)` 인덱스. 적용한 뒤 `VACUUM (ANALYZE) performances;`를 따로 한 번 실행한다. |
| `wishlists.sql` | 000 이전에 만든 DB | 이력. 빈 DB에는 적용하지 않는다(000에 포함). |
| `kopis_url_columns_text.sql` | 000 이전에 만든 DB | 이력. 예매처·극장 웹사이트 URL 컬럼을 `text`로 넓힌다(2026-09). 빈 DB에는 적용하지 않는다(000에 포함). |

## 스키마를 바꿀 때

1. 엔티티를 바꾸는 PR에 번호 스크립트(`001_설명.sql`)를 함께 넣는다. `000_schema.sql`은 다시 뽑지 않는다(이미 적용한 서버와 어긋난다).
2. 스크립트 안에 `BEGIN`/`COMMIT`을 넣지 않는다. 넣으면 아래 적용 명령의 `--single-transaction` 트랜잭션이 중간에 커밋된다.
3. 트랜잭션 안에서 실행할 수 없는 문장(`CREATE INDEX CONCURRENTLY` 등)은 별도 번호 스크립트로 분리하고, 아래 기록 표의 비고에 "트랜잭션 없이 적용"이라고 적는다. 그 스크립트만 `--single-transaction` 없이 `ON_ERROR_STOP`만 붙여 적용한다.
4. `ddl-auto: validate`가 잡지 **않는** 차이가 있다. 이런 변경은 앱이 뜨는 것만으로 적용 여부를 판단하지 말고, 아래 "확인 쿼리"처럼 직접 조회한다.
   - 컬럼 길이(`varchar(255)`와 `text`의 차이)
   - 외래키의 `ON DELETE` 동작
   - 확장(PostGIS가 없어도 앱은 뜨고, 지도 API가 `type "geography" does not exist`로 500을 낸다)

## 적용

적용 순서는 **로컬 확인 → 개발 서버 → 운영 서버**다. 서버에 적용하기 전에 해당 DB를 백업한다.

첫 오류에서 멈추고 전체를 롤백하는 방식으로만 적용한다. `psql`은 기본적으로 오류가 나도 다음 문장을 계속 실행하므로, 옵션 없이 적용하면 일부만 적용된 DB가 남을 수 있다.

```bash
psql -v ON_ERROR_STOP=1 --single-transaction -U <계정> -d <DB명> -f docs/sql/<파일>
```

Docker DB라면 파일을 컨테이너에 복사한 뒤 같은 옵션으로 실행한다.

```bash
docker compose cp docs/sql/<파일> postgres:/tmp/<파일>
docker compose exec postgres psql -v ON_ERROR_STOP=1 --single-transaction -U <계정> -d <DB명> -f /tmp/<파일>
```

개발·운영 서버에서는 `docker compose` 대신 `sudo deploy/compose.sh`를 쓴다(서버 환경 파일과 서버 설정을 함께 읽는다. `docs/docker/04-dev-server-plan.md` 3단계). 계정·DB명은 컨테이너의 환경변수로 넘긴다.

```bash
sudo deploy/compose.sh cp docs/sql/<파일> postgres:/tmp/<파일>
sudo deploy/compose.sh exec -T postgres sh -c 'psql -v ON_ERROR_STOP=1 --single-transaction -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f /tmp/<파일>'
```

- 종료 코드가 0이 아니면 아무것도 적용되지 않은 것이다. 오류를 해결하고 다시 적용한다.
- `000_schema.sql`은 빈 DB 전용이다. 테이블이 이미 있으면 첫 `CREATE TABLE`에서 멈추고 전체가 롤백된다.
- `000_schema.sql`은 PostGIS 확장을 만들므로 superuser로 실행한다. 앱 전용 일반 계정으로 적용하려면 관리자가 그 DB에 `CREATE EXTENSION postgis;`를 먼저 실행해 둔다. 스크립트는 `IF NOT EXISTS`라 이 줄을 건너뛰고, 테이블은 적용한 계정 소유로 만들어진다.

## 확인 쿼리

```sql
-- 확장
select extname, extversion from pg_extension;

-- 컬럼 타입 (예: URL 컬럼이 text인지)
select table_name, column_name, data_type, character_maximum_length
from information_schema.columns
where (table_name, column_name) in (('performance_ticketing_sites', 'url'), ('theatres', 'website_url'));

-- 외래키 동작 (예: 찜이 사용자·공연 삭제를 따라 지워지는지)
select conname, pg_get_constraintdef(oid) from pg_constraint where conrelid = 'wishlists'::regclass and contype = 'f';
```

## 적용 기록

서버별로 어디까지 적용했는지 적는다. **종료 코드 0을 확인한 뒤에만** 기록한다.

| 서버 | 파일 | 적용일 | 적용한 사람 | 비고 |
| --- | --- | --- | --- | --- |
| 개발 | `000_schema.sql` | 2026-09-27 | 양덕관 | 배포 커밋 `774557a`. 첫 시도는 PostGIS 초기화 중 적용돼 롤백됐고(healthcheck 수정, `docs/docker/04-dev-server-plan.md` 3단계), 재적용은 종료 코드 0. 확인 쿼리 정상(PostGIS 3.6.4, 테이블 7개, URL 컬럼 `text`, 찜 외래키 `ON DELETE CASCADE`) |
| 개발 | `001_wishlist_indexes.sql` | 2026-09-29 | 양덕관 | 배포 커밋 `5d7ccb2`. 적용 전 백업(`findtheatre-20260929-194409.dump`), 종료 코드 0, `\di`로 인덱스 2개 확인. 이어서 `deploy.sh`로 `9460674` 배포 `SUCCESS` |
| 운영 | | | | |

## 남은 결정

- 운영 DB를 만들기 전에 Flyway 도입 여부를 다시 결정한다(`docs/docker/05-prod-server-plan.md`). 수동 번호 스크립트는 적용 이력을 사람이 관리해야 한다. 운영 이후에 도입하더라도 기존 DB에 baseline으로 붙일 수 있다.
