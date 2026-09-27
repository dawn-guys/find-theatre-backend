-- KOPIS에서 오는 URL 컬럼 두 개를 varchar(255)에서 text로 넓힌다.
--   - performance_ticketing_sites.url: 예매처 URL이 255자를 넘어 공연 저장이 실패했다(PF300163, 322자).
--   - theatres.website_url: 극장이 직접 입력하는 주소라 길이를 예측할 수 없다.
--
-- 대상: 이미 스키마가 있는 DB(팀원 로컬 DB 등). 로컬의 ddl-auto: update는 기존 컬럼의 타입을 바꾸지 않는다.
-- 빈 DB는 엔티티에서 뽑은 000_schema.sql에 이미 text로 들어 있으므로 적용하지 않아도 된다(docs/docker/03-schema-plan.md).
-- PostgreSQL에서 varchar -> text 변경은 테이블을 다시 쓰지 않으며, 여러 번 적용해도 결과가 같다.
--
-- 적용 예시 (로컬 docker, 첫 오류에서 멈추고 전체 롤백):
--   docker compose cp docs/sql/kopis_url_columns_text.sql postgres:/tmp/kopis_url_columns_text.sql
--   docker compose exec postgres psql -v ON_ERROR_STOP=1 --single-transaction -U findtheatre -d findtheatre -f /tmp/kopis_url_columns_text.sql

ALTER TABLE performance_ticketing_sites ALTER COLUMN url TYPE text;
ALTER TABLE theatres ALTER COLUMN website_url TYPE text;
