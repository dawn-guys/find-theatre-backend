-- 공연 검색용 인덱스 추가
--
-- performances (start_date, id, end_date, name, genre, theatre_id)
--    공연 검색(GET /api/performances/search)은 이름에서 공백을 뺀 뒤 가운데 일치로 찾으므로 모든 행을 봐야 한다.
--    테이블에는 줄거리·출연진 같은 긴 글이 함께 있어, 캐시가 비었을 때 테이블 전체를 디스크에서 읽으면 느리다.
--    검색 조건과 정렬에 쓰는 컬럼만 인덱스에 담아, 테이블 대신 이 인덱스만 읽고 id를 찾게 한다.
--
-- 엔티티(@Table indexes)에도 같은 이름으로 선언해 두었다. 로컬(ddl-auto: update)은 자동으로 만들어지고,
-- 서버(validate)는 이 스크립트로 만든다. validate는 인덱스 유무를 검사하지 않으므로 적용을 빠뜨리면
-- 앱은 그대로 뜨고 검색만 느리다.
--
-- 적용한 뒤 VACUUM (ANALYZE) performances; 를 한 번 실행한다. 인덱스만 읽는 조회는 VACUUM이 남기는 기록이 있어야
-- 테이블을 다시 확인하지 않는다. VACUUM은 트랜잭션 안에서 실행할 수 없어 이 파일에 넣지 않았다.

CREATE INDEX IF NOT EXISTS idx_performances_search
    ON public.performances (start_date, id, end_date, name, genre, theatre_id);
