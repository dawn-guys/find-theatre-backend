-- 로컬 테스트 전용 계정·DB 준비 스크립트 (./gradlew build의 DB 연동 테스트용)
--
-- 개발 DB가 있는 PostgreSQL에 테스트 전용 계정과 그 계정이 소유한 테스트 DB를 만든다.
-- 테스트 계정은 superuser가 아니고 개발 DB 테이블에 권한이 없어서, 설정을 잘못해 테스트가
-- 개발 DB를 가리켜도 테이블을 만들거나 지우거나 고칠 수 없다.
--
-- 실행(관리자 계정으로, --single-transaction 없이 — CREATE DATABASE는 트랜잭션 안에서 실행할 수 없다):
--   Docker:   docker compose exec -T postgres psql -v ON_ERROR_STOP=1 -U <POSTGRES_USER> -d postgres -f - < scripts/local-test-db-setup.sql
--   그 외:    psql -v ON_ERROR_STOP=1 -h localhost -p 5432 -U <관리자 계정> -d postgres -f scripts/local-test-db-setup.sql
--
-- 이름·비밀번호를 바꾸려면 -v test_user=... -v test_db=... -v test_password=... 을 붙인다.
-- (기본값: 모두 findtheatre_test. test_db는 _test로 끝나야 한다.)
--
-- 여러 번 실행해도 안전하다. 다만 이미 있는 객체를 무조건 유지하지 않는다:
-- 검증을 먼저 모두 하고, 하나라도 기대와 다르면 아무것도 바꾸지 않고 오류로 멈춘다.
-- 이때는 원인(예: 같은 이름의 superuser 계정)을 직접 확인해 정리한 뒤 다시 실행한다.
-- 기존 계정의 비밀번호는 바꾸지 않는다.

\set ON_ERROR_STOP on

\if :{?test_user}
\else
    \set test_user findtheatre_test
\endif
\if :{?test_db}
\else
    \set test_db findtheatre_test
\endif
\if :{?test_password}
\else
    \set test_password findtheatre_test
\endif

-- DO 블록 안에서는 psql 변수를 쓸 수 없으므로 세션 설정으로 넘긴다.
-- (\gset은 결과를 화면에 찍지 않으려고 쓴다. 만들어지는 psql 변수는 쓰지 않는다.)
SELECT set_config('findtheatre_setup.test_user', :'test_user', false) AS setup_user,
       set_config('findtheatre_setup.test_db', :'test_db', false) AS setup_db
\gset

-- 1. 검증: 여기서 실패하면 아무것도 바뀌지 않는다.
DO $$
DECLARE
    v_user text := current_setting('findtheatre_setup.test_user');
    v_db text := current_setting('findtheatre_setup.test_db');
    v_role pg_roles%ROWTYPE;
    v_owner text;
BEGIN
    IF NOT (SELECT rolsuper FROM pg_roles WHERE rolname = current_user) THEN
        RAISE EXCEPTION '관리자(superuser) 계정으로 실행해야 합니다. 현재 계정: %', current_user;
    END IF;

    IF v_db !~ '_test$' THEN
        RAISE EXCEPTION '테스트 DB 이름은 _test로 끝나야 합니다: %', v_db;
    END IF;

    SELECT * INTO v_role FROM pg_roles WHERE rolname = v_user;
    IF FOUND THEN
        IF v_role.rolsuper OR v_role.rolcreatedb OR v_role.rolcreaterole
                OR v_role.rolreplication OR v_role.rolbypassrls THEN
            RAISE EXCEPTION '기존 계정 %에 불필요한 권한이 있습니다(superuser/createdb/createrole/replication/bypassrls 중 하나). 직접 확인 후 정리하세요.', v_user;
        END IF;
        IF NOT v_role.rolcanlogin THEN
            RAISE EXCEPTION '기존 계정 %이 로그인할 수 없습니다(NOLOGIN). 직접 확인 후 정리하세요.', v_user;
        END IF;
        IF EXISTS (SELECT 1 FROM pg_auth_members WHERE member = v_role.oid) THEN
            RAISE EXCEPTION '기존 계정 %이 다른 역할의 멤버입니다(권한을 물려받을 수 있음). 직접 확인 후 정리하세요.', v_user;
        END IF;
    END IF;

    SELECT pg_get_userbyid(datdba) INTO v_owner FROM pg_database WHERE datname = v_db;
    IF FOUND AND v_owner IS DISTINCT FROM v_user THEN
        RAISE EXCEPTION '기존 DB %의 소유자가 %입니다(기대: %). 직접 확인 후 정리하세요.', v_db, v_owner, v_user;
    END IF;
END
$$;

-- 2. 없는 것만 만든다.
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS',
              :'test_user', :'test_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'test_user')
\gexec

SELECT format('CREATE DATABASE %I OWNER %I', :'test_db', :'test_user')
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = :'test_db')
\gexec

-- 3. PostGIS 확장(이미지에 있을 때만). CREATE EXTENSION은 관리자 권한이 필요해 여기서 만든다.
\connect :"test_db"

SELECT EXISTS (SELECT 1 FROM pg_available_extensions WHERE name = 'postgis') AS has_postgis
\gset
\if :has_postgis
    CREATE EXTENSION IF NOT EXISTS postgis;
\else
    \echo 'postgis 확장이 이 PostgreSQL에 없어 건너뜁니다.'
\endif

\echo 테스트 DB 준비 완료: DB=:test_db 계정=:test_user
