-- 찜 조회용 인덱스 추가
--
-- 1) wishlists (user_id, created_at)
--    찜 목록·캘린더는 "내 찜을 찜한 시각 내림차순"으로만 읽는다. UNIQUE (user_id, performance_id)는
--    user_id 조회에는 쓰이지만 created_at 정렬에는 도움이 안 되어 정렬용 인덱스를 따로 둔다.
--    created_at DESC는 btree를 역방향으로 훑으면 되므로 오름차순 인덱스 하나로 충분하다.
--
-- 2) performances (start_date, end_date)
--    공연 검색의 기간 필터와 KOPIS 동기화의 기간 재검증(findKopisIdsOverlapping)이 쓴다.
--    찜 캘린더는 찜한 행에서 공연을 PK로 따라가므로 이 인덱스를 쓰지 않는다.
--
-- 엔티티(@Table indexes)에도 같은 이름으로 선언해 두었다. 로컬(ddl-auto: update)은 자동으로 만들어지고,
-- 서버(validate)는 이 스크립트로 만든다. validate는 인덱스 유무를 검사하지 않으므로 적용을 빠뜨리면
-- 앱은 그대로 뜨고 조회만 느려진다.

CREATE INDEX IF NOT EXISTS idx_wishlists_user_created_at
    ON public.wishlists (user_id, created_at);

CREATE INDEX IF NOT EXISTS idx_performances_start_end_date
    ON public.performances (start_date, end_date);
