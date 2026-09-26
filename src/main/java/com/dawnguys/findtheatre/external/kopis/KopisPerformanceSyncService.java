package com.dawnguys.findtheatre.external.kopis;

import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.Abort;
import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.Chunk;
import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.ListedCounts;
import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.PageLimit;
import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.Phase;
import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.RecheckCounts;
import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.SliceCounts;
import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.Status;
import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceDetailItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceItem;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.client.RestClientException;

/**
 * KOPIS 공연 목록을 조회 범위의 31일 구간·페이지 단위로 훑으며 DB에 반영한다.
 *
 * <ul>
 *   <li>INSERT_ONLY(로컬 적재): 전체 목록에서 DB에 없는 공연만 insert한다.</li>
 *   <li>DAILY(서버 매일 동기화): ① 변경분 갱신 — afterdate 목록의 공연을 upsert,
 *       ② 전체 목록 처리 — 없는 공연은 insert, 오늘 요일 조각에 속한 기존 공연은 재검증(update), 그 외는 스킵,
 *       ③ 범위 밖 이동 재검증 — 기간이 범위와 겹치는데 목록에 없던 DB 공연을 ID로 다시 조회해 갱신.</li>
 * </ul>
 *
 * KOPIS 호출은 트랜잭션 밖에서 하고, 저장만 KopisPerformanceWriter의 트랜잭션 안에서 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KopisPerformanceSyncService {

    private static final int MAX_DATE_RANGE_DAYS = 31;
    private static final int PAGE_SIZE = 100;
    // 한 구간에서 비정상적으로 페이지가 끝나지 않는 경우(예: KOPIS가 같은 페이지를 반복 응답)
    // API를 무한 호출하며 재차단당하지 않도록 구간당 페이지 수 상한을 둔다.
    private static final int MAX_PAGES_PER_CHUNK = 50;
    // 기존 공연을 공연 ID 해시로 요일별 7조각에 고정 배정해, 매일 그날 조각만 재검증한다.
    private static final int SLICE_COUNT = 7;

    private final KopisClient kopisClient;
    private final KopisApiThrottle kopisApiThrottle;
    private final KopisTheatreSyncService kopisTheatreSyncService;
    private final PerformanceRepository performanceRepository;
    private final TheatreRepository theatreRepository;
    private final KopisPerformanceWriter kopisPerformanceWriter;

    public KopisSyncResult sync(KopisSyncRequest request) {
        SyncRun run = new SyncRun(request);
        if (request.isDaily()) {
            log.info("KOPIS 공연 동기화 시작 - 범위: {}~{}, 변경분 기준: {} 이후, 오늘 조각: {}",
                    request.startDate(), request.endDate(), request.changedSince(), sliceOf(request.today()));
        }

        try {
            if (request.isDaily()) {
                forEachListedPerformance(run, Phase.CHANGED, request.changedSince(), item -> handleChanged(run, item));
            }
            forEachListedPerformance(run, Phase.FULL_LIST, null, item -> handleListed(run, item));
            run.fullListCompleted = run.pageLimits.stream().noneMatch(limit -> limit.phase() == Phase.FULL_LIST);
            if (request.isDaily()) {
                // 목록을 끝까지 보지 못했으면 멀쩡한 공연을 "목록에서 빠졌다"고 오판하므로 재검증하지 않는다.
                // (앞 단계가 중단됐으면 예외로 여기까지 오지 않는다.)
                if (run.pageLimits.isEmpty()) {
                    recheckUnlisted(run);
                } else {
                    log.warn("경고: 페이지 상한에 걸린 구간이 있어 범위 밖 재검증을 건너뜁니다.");
                }
            }
        } catch (RestClientException e) {
            run.abort("KOPIS 호출 실패(재시도 소진) - " + e.getMessage());
            log.error("KOPIS 호출 실패로 적재를 중단합니다 - {}", e.getMessage());
        } catch (KopisSyncAbortedException e) {
            run.abort(e.getMessage());
            log.error("KOPIS 적재가 중단됐습니다 - {}", e.getMessage());
        } catch (RuntimeException e) {
            // 공연 1건의 문제가 아닌 오류(DB 접속 불가, 목록 처리 중 DB 조회 실패 등). 어떤 경우든 결과와 요약은 남긴다.
            run.abort("예상하지 못한 오류 - " + e);
            log.error("오류로 적재를 중단합니다 - {}", e.toString(), e);
        }

        KopisSyncResult result = run.toResult();
        printSummary(request, result);
        return result;
    }

    /**
     * 같은 공연 ID는 요일이 같으면 항상 같은 조각이다(String.hashCode는 Java 명세로 값이 정해져 있다).
     * 월요일=0 … 일요일=6.
     */
    static boolean isTodaysSlice(String kopisId, LocalDate today) {
        return Math.floorMod(kopisId.hashCode(), SLICE_COUNT) == sliceOf(today);
    }

    private static int sliceOf(LocalDate day) {
        return day.getDayOfWeek().getValue() - 1;
    }

    private void forEachListedPerformance(SyncRun run, Phase phase, LocalDate afterDate,
            Consumer<KopisPerformanceItem> handler) {
        KopisSyncRequest request = run.request;
        for (LocalDate chunkStart = request.startDate(); !chunkStart.isAfter(request.endDate());
                chunkStart = chunkStart.plusDays(MAX_DATE_RANGE_DAYS)) {
            Chunk chunk = new Chunk(chunkStart, minDate(chunkStart.plusDays(MAX_DATE_RANGE_DAYS - 1), request.endDate()));
            if (request.isDaily()) {
                log.info("[{}] {}~{} 구간 조회", phase, chunk.startDate(), chunk.endDate());
            }

            // 상한 페이지 다음 페이지까지 조회해 본다. 거기에도 데이터가 있을 때만 "상한에 걸렸다"고 판단한다
            // (마지막 페이지 번호가 딱 상한인 것은 정상 종료다).
            for (int page = 1; page <= MAX_PAGES_PER_CHUNK + 1; page++) {
                run.at(phase, chunk, page);
                List<KopisPerformanceItem> items = fetchPage(chunk, page, afterDate, request.deadline());
                if (items.isEmpty()) {
                    break;
                }
                if (page > MAX_PAGES_PER_CHUNK) {
                    log.warn("경고: {}~{} 구간이 페이지 상한({})에 도달해 중단했습니다.",
                            chunk.startDate(), chunk.endDate(), MAX_PAGES_PER_CHUNK);
                    run.pageLimits.add(new PageLimit(phase, chunk, MAX_PAGES_PER_CHUNK));
                    break;
                }
                items.forEach(handler);
            }
        }
    }

    /** ① 변경분 갱신: 목록에 나온 공연을 모두 상세 조회해 upsert한다. */
    private void handleChanged(SyncRun run, KopisPerformanceItem item) {
        String kopisId = item.getMt20id();
        if (!run.processed.add(kopisId)) {
            return; // 기간이 긴 공연은 여러 구간에 나온다.
        }
        run.currentKopisId = kopisId;
        saveListed(run, kopisId);
    }

    /** ② 전체 목록 처리: 없으면 insert, 오늘 조각인 기존 공연은 재검증, 그 외는 스킵. */
    private void handleListed(SyncRun run, KopisPerformanceItem item) {
        String kopisId = item.getMt20id();
        if (!run.listed.add(kopisId)) {
            return; // 기간이 긴 공연은 여러 구간에 나온다.
        }
        run.currentKopisId = kopisId;
        boolean todaysSlice = run.request.isDaily() && isTodaysSlice(kopisId, run.request.today());

        if (run.processed.contains(kopisId)) {
            // 변경분 갱신에서 이미 상세 조회했다. 다시 조회하지 않는다.
            if (todaysSlice) {
                run.sliceTarget++;
                run.sliceExcluded++;
            }
            // 변경분 갱신에서 저장에 실패했더라도 원래 DB에 있던 공연이면 목록 기준으로는 "DB에 있음"이다.
            run.countListed(run.saved.contains(kopisId) || performanceRepository.existsByKopisId(kopisId));
            return;
        }
        // 아래에서 존재 확인·저장이 끝나기 전에 실행이 중단되면(예외) 이 공연은 "미확인"으로 남는다.
        if (!performanceRepository.existsByKopisId(kopisId)) {
            run.processed.add(kopisId);
            run.countListed(saveListed(run, kopisId));
            return;
        }
        // DB에 있음을 확인했다. 이후 조각 재검증이 실패하거나 중단돼도 DB에는 있다.
        run.countListed(true);
        if (todaysSlice) {
            run.sliceTarget++;
            run.processed.add(kopisId);
            if (saveListed(run, kopisId)) {
                run.sliceUpdated++;
            } else {
                run.sliceFailed++;
            }
            return;
        }
        run.skipped++;
    }

    /**
     * ③ 범위 밖 이동 재검증: DB에서 기간이 조회 범위와 겹치는데 이번 전체 목록에 없던 공연을 ID로 다시 조회해 갱신한다.
     * 일정이 범위 밖(예: +89일 이후)으로 연기돼 목록에서 빠진 공연의 옛 일정이 남지 않게 한다.
     * 이번 실행에서 이미 상세 조회한 공연(변경분 갱신)은 다시 조회하지 않는다.
     * KOPIS에 상세가 없으면 삭제하지 않고 로그만 남긴다.
     */
    private void recheckUnlisted(SyncRun run) {
        run.at(Phase.RECHECK, null, null);
        List<String> targets = performanceRepository
                .findKopisIdsOverlapping(run.request.startDate(), run.request.endDate()).stream()
                .filter(kopisId -> !run.listed.contains(kopisId) && !run.processed.contains(kopisId))
                .sorted()
                .toList();
        log.info("[{}] 목록에 없던 공연 {}건 재조회", Phase.RECHECK, targets.size());
        run.recheckTarget = targets.size();

        for (String kopisId : targets) {
            run.currentKopisId = kopisId;
            run.processed.add(kopisId);
            switch (saveFromKopis(run, kopisId)) {
                case SAVED -> run.recheckUpdated++;
                case NOT_FOUND -> {
                    log.info("정보: {} 상세 조회 결과가 없습니다(KOPIS에서 삭제됐을 수 있음). 삭제하지 않고 그대로 둡니다.", kopisId);
                    run.recheckNotFound++;
                }
                case FAILED -> run.recheckFailed++;
            }
        }
    }

    /**
     * 목록(①·②)에 나온 공연을 저장한다. 상세가 없으면 이 공연만 실패로 센다.
     *
     * @return 저장했으면 true
     */
    private boolean saveListed(SyncRun run, String mt20id) {
        SaveOutcome outcome = saveFromKopis(run, mt20id);
        if (outcome == SaveOutcome.NOT_FOUND) {
            log.warn("경고: {} 상세 조회 결과가 없어 건너뜁니다.", mt20id);
            run.failed++;
        }
        return outcome == SaveOutcome.SAVED;
    }

    private enum SaveOutcome { SAVED, NOT_FOUND, FAILED }

    /**
     * 상세 조회 → (없으면) 극장 생성 → 저장. 공연 1건의 문제는 실패로 세고 계속 진행한다.
     * 상세가 없는 경우(NOT_FOUND)를 어떻게 셀지는 호출부가 정한다.
     */
    private SaveOutcome saveFromKopis(SyncRun run, String mt20id) {
        KopisSyncDeadline deadline = run.request.deadline();
        try {
            KopisPerformanceDetailItem detail = kopisApiThrottle.call(() -> kopisClient.fetchPerformanceDetail(mt20id), deadline);
            if (detail == null) {
                return SaveOutcome.NOT_FOUND;
            }

            Theatre theatre = theatreRepository.findByKopisId(detail.getMt10id())
                    .orElseGet(() -> kopisTheatreSyncService.createTheatre(detail.getMt10id(), detail.getFacilityName(), deadline));

            if (kopisPerformanceWriter.upsert(detail, theatre) == KopisPerformanceWriter.Result.INSERTED) {
                run.inserted++;
            } else {
                run.updated++;
            }
            run.saved.add(mt20id);
            return SaveOutcome.SAVED;
        } catch (RestClientException | KopisSyncAbortedException e) {
            // KOPIS 호출 자체가 실패했거나(차단/네트워크 오류 등) 실행을 멈추라는 신호(인터럽트·실행 시간 한도)라서
            // 공연 1건의 문제가 아니다. 다음 공연으로 넘어가지 않고 즉시 중단한다.
            throw e;
        } catch (DataAccessResourceFailureException | CannotCreateTransactionException e) {
            // DB에 접속할 수 없다. 계속하면 모든 공연이 실패하면서 KOPIS 상세 호출만 낭비하므로 즉시 중단한다.
            throw e;
        } catch (Exception e) {
            // 이 공연 한 건의 데이터 형식·저장 문제(예: 예상 밖 날짜 포맷)일 뿐이므로
            // 이 건만 건너뛰고 계속 진행한다.
            log.warn("경고: {} 적재 중 오류로 건너뜁니다 - {}", mt20id, e.toString());
            run.failed++;
            return SaveOutcome.FAILED;
        }
    }

    private List<KopisPerformanceItem> fetchPage(Chunk chunk, int page, LocalDate afterDate, KopisSyncDeadline deadline) {
        return kopisApiThrottle.call(
                () -> kopisClient.fetchPerformances(chunk.startDate(), chunk.endDate(), page, PAGE_SIZE, afterDate),
                deadline);
    }

    private static String listedLine(ListedCounts listed) {
        return String.format("  전체 목록에서 본 공연: %d건 = DB에 있음: %d건 + 없음: %d건 + 미확인: %d건 (목록 조회: %s)",
                listed.total(), listed.inDb(), listed.missing(), listed.unknown(),
                listed.complete() ? "끝까지 완료" : "완료되지 않음(중단 또는 페이지 상한)");
    }

    /** 종료 요약. 결과 상태에 따라 SUCCESS는 info, PARTIAL은 warn, ABORTED는 error로 남긴다. */
    private static void printSummary(KopisSyncRequest request, KopisSyncResult result) {
        List<String> lines = new ArrayList<>();
        ListedCounts listed = result.listed();
        if (!request.isDaily()) {
            lines.add(String.format("KOPIS 공연 적재 종료 - 신규: %d건, 스킵(이미 존재): %d건, 실패: %d건",
                    result.inserted(), result.skipped(), result.failed()));
            lines.add(listedLine(listed));
        } else {
            SliceCounts slice = result.slice();
            lines.add(String.format("KOPIS 공연 동기화 종료 - 상태: %s, 신규: %d건, 갱신: %d건, 스킵: %d건, 실패: %d건",
                    result.status(), result.inserted(), result.updated(), result.skipped(), result.failed()));
            lines.add(listedLine(listed));
            lines.add(String.format("  조각 재검증 - 오늘 조각 대상: %d건 = 앞 단계에서 제외: %d건 + 조각 갱신: %d건 + 조각 실패: %d건",
                    slice.target(), slice.excluded(), slice.updated(), slice.failed()));
            RecheckCounts recheck = result.recheck();
            if (recheck == null) {
                lines.add("  범위 밖 재검증 - 하지 않음(앞 단계가 중단됐거나 페이지 상한에 걸림)");
            } else {
                lines.add(String.format("  범위 밖 재검증 - 대상: %d건 = 갱신: %d건 + KOPIS에 없음: %d건 + 실패: %d건",
                        recheck.target(), recheck.updated(), recheck.notFound(), recheck.failed()));
            }
        }
        for (PageLimit limit : result.pageLimits()) {
            lines.add(String.format("  페이지 상한: %s 단계, %s~%s 구간, %d페이지까지만 처리", limit.phase(),
                    limit.chunk().startDate(), limit.chunk().endDate(), limit.lastPage()));
        }
        if (result.abort() != null) {
            Abort abort = result.abort();
            String where = abort.chunk() != null
                    ? String.format("%s~%s 구간, %d페이지", abort.chunk().startDate(), abort.chunk().endDate(), abort.page())
                    : "구간 없음";
            lines.add(String.format("  중단 위치: %s 단계, %s, 공연: %s - %s", abort.phase(), where,
                    abort.kopisId() != null ? abort.kopisId() : "-", abort.reason()));
        }

        for (String line : lines) {
            switch (result.status()) {
                case SUCCESS -> log.info(line);
                case PARTIAL -> log.warn(line);
                case ABORTED -> log.error(line);
            }
        }
    }

    private static LocalDate minDate(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    /** 실행 한 번의 진행 상태. */
    private static final class SyncRun {

        private final KopisSyncRequest request;
        // 이번 실행에서 상세 조회를 시도한 공연(성공·실패 무관). 같은 공연을 두 번 조회하지 않는다.
        private final Set<String> processed = new HashSet<>();
        // 이번 실행에서 저장에 성공한 공연.
        private final Set<String> saved = new HashSet<>();
        // 전체 목록에서 본 공연. 범위 밖 재검증에서 "목록에 없던 공연"을 찾을 때 쓴다.
        private final Set<String> listed = new HashSet<>();
        private final List<PageLimit> pageLimits = new ArrayList<>();

        private int inserted;
        private int updated;
        private int skipped;
        private int failed;
        // 전체 목록에서 본 공연 중 DB에 있음·없음을 확인한 수. 나머지는 미확인이다.
        private int listedInDb;
        private int listedMissing;
        private boolean fullListCompleted;
        private int sliceTarget;
        private int sliceExcluded;
        private int sliceUpdated;
        private int sliceFailed;
        // 범위 밖 재검증을 시작했으면 0 이상. 하지 않았으면 -1.
        private int recheckTarget = -1;
        private int recheckUpdated;
        private int recheckNotFound;
        private int recheckFailed;

        private Phase currentPhase;
        private Chunk currentChunk;
        private Integer currentPage;
        private String currentKopisId;
        private Abort abort;

        private SyncRun(KopisSyncRequest request) {
            this.request = request;
        }

        private void at(Phase phase, Chunk chunk, Integer page) {
            this.currentPhase = phase;
            this.currentChunk = chunk;
            this.currentPage = page;
            this.currentKopisId = null;
        }

        private void countListed(boolean inDb) {
            if (inDb) {
                listedInDb++;
            } else {
                listedMissing++;
            }
        }

        private void abort(String reason) {
            this.abort = new Abort(currentPhase, currentChunk, currentPage, currentKopisId, reason);
        }

        private KopisSyncResult toResult() {
            Status status;
            if (abort != null) {
                status = Status.ABORTED;
            } else if (failed > 0 || !pageLimits.isEmpty()) {
                status = Status.PARTIAL;
            } else {
                status = Status.SUCCESS;
            }
            return new KopisSyncResult(status, inserted, updated, skipped, failed,
                    new ListedCounts(listed.size(), listedInDb, listedMissing,
                            listed.size() - listedInDb - listedMissing, fullListCompleted),
                    new SliceCounts(sliceTarget, sliceExcluded, sliceUpdated, sliceFailed),
                    List.copyOf(pageLimits),
                    recheckTarget < 0 ? null
                            : new RecheckCounts(recheckTarget, recheckUpdated, recheckNotFound, recheckFailed),
                    abort);
        }
    }
}
