package com.dawnguys.findtheatre.external.kopis;

import java.time.LocalDate;
import java.util.List;

/**
 * 공연 동기화 결과.
 *
 * @param status            ABORTED(KOPIS 호출 실패·실행 시간 한도·인터럽트·DB 접속 불가 등 공연 1건의 문제가 아닌 오류로 중단) /
 *                          PARTIAL(중단은 없지만 개별 공연 실패가 있거나 페이지 상한에 걸린 구간이 있음) /
 *                          SUCCESS(끝까지 실행했고 실패 0건)
 * @param inserted          새로 저장한 공연 수
 * @param updated           갱신한 공연 수(변경분 갱신 + 조각 갱신 + 범위 밖 재검증). 상세 조회해 DB에 반영한 건수이며,
 *                          값이 이미 같았던 공연도 포함한다(이 경우 실제 UPDATE가 없어 updated_at도 그대로다).
 * @param skipped           이미 있어서 상세 조회 없이 건너뛴 공연 수
 * @param failed            개별 공연 처리 실패 수(조각 실패 포함)
 * @param listed            전체 목록에서 본 공연이 DB에 있는지(있음/없음/미확인)와 목록을 끝까지 조회했는지
 * @param slice             요일별 조각 재검증 건수(DAILY 전용, INSERT_ONLY는 모두 0)
 * @param pageLimits        페이지 상한에 걸려 끝까지 조회하지 못한 곳(단계별로 따로 남는다)
 * @param recheck           범위 밖 이동 재검증 건수. 실행하지 않았으면 null
 *                          (INSERT_ONLY이거나, 앞 단계가 중단됐거나 페이지 상한에 걸린 경우)
 * @param abort             중단 위치와 사유(중단되지 않았으면 null)
 */
public record KopisSyncResult(
        Status status,
        int inserted,
        int updated,
        int skipped,
        int failed,
        ListedCounts listed,
        SliceCounts slice,
        List<PageLimit> pageLimits,
        RecheckCounts recheck,
        Abort abort) {

    public enum Status { SUCCESS, PARTIAL, ABORTED }

    /** 동기화 단계. */
    public enum Phase { CHANGED, FULL_LIST, RECHECK }

    public record Chunk(LocalDate startDate, LocalDate endDate) {
    }

    /**
     * 범위의 공연이 모두 DB에 들어갔다고 말할 수 있는 것은 complete이고 missing·unknown이 모두 0일 때뿐이다.
     *
     * @param total    전체 목록에서 본 공연(여러 구간에 나온 공연은 1건)
     * @param inDb     DB에 있음을 확인한 공연(이미 있었거나 이번에 저장)
     * @param missing  DB에 없음을 확인한 공연(저장 실패·상세 없음)
     * @param unknown  확인하지 못한 공연(처리 중 실행이 중단됐거나 DB 조회가 실패). total = inDb + missing + unknown
     * @param complete 전체 목록을 모든 구간에서 끝까지 조회했는지(중단·페이지 상한이 없었는지).
     *                 false면 목록에 있었지만 보지 못한 공연이 더 있을 수 있다.
     */
    public record ListedCounts(int total, int inDb, int missing, int unknown, boolean complete) {
    }

    /**
     * @param phase    상한에 걸린 단계
     * @param chunk    상한에 걸린 구간
     * @param lastPage 처리한 마지막 페이지(= 상한). 그다음 페이지에도 데이터가 있었지만 처리하지 않았다.
     */
    public record PageLimit(Phase phase, Chunk chunk, int lastPage) {
    }

    /**
     * @param target   전체 목록에 나온 공연 중 오늘 조각인 기존 공연(이번 실행의 변경분 갱신에서 저장된 공연 포함)
     * @param excluded 그중 이번 실행의 앞 단계(변경분 갱신)에서 이미 처리돼 다시 조회하지 않은 공연
     * @param updated  조각 재검증으로 갱신한 공연
     * @param failed   조각 재검증 실패
     *                 끝까지 실행됐다면 target = excluded + updated + failed가 성립한다.
     */
    public record SliceCounts(int target, int excluded, int updated, int failed) {
    }

    /**
     * @param target   DB에서 기간이 조회 범위와 겹치는데 이번 전체 목록에 없던 공연(이번 실행에서 이미 상세 조회한 공연 제외)
     * @param updated  ID로 다시 조회해 갱신한 공연
     * @param notFound KOPIS에 상세가 없어 그대로 둔 공연(삭제하지 않는다. 실패로 세지 않는다)
     * @param failed   재검증 실패(전체 실패 수에도 포함)
     *                 끝까지 실행됐다면 target = updated + notFound + failed가 성립한다.
     */
    public record RecheckCounts(int target, int updated, int notFound, int failed) {
    }

    /**
     * @param phase   중단된 단계
     * @param chunk   중단된 구간(RECHECK 단계는 null)
     * @param page    중단된 페이지 — 그 페이지의 목록 조회 또는 그 페이지에 나온 공연 처리 중(RECHECK 단계는 null)
     * @param kopisId 처리 중이던 공연(목록 조회 중에 멈췄으면 null)
     * @param reason  사유
     */
    public record Abort(Phase phase, Chunk chunk, Integer page, String kopisId, String reason) {
    }
}
