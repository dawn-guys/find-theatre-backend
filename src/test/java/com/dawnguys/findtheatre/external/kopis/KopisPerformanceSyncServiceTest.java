package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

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
import com.dawnguys.findtheatre.support.MutableClock;
import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.mockito.stubbing.Answer;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.InvalidDataAccessResourceUsageException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.client.RestClientException;

/**
 * KOPIS 목록·상세 응답과 DB를 메모리 가짜로 두고 동기화 흐름을 검증한다.
 * 목록은 (변경분/전체, 구간 시작일)별 페이지 목록으로, DB는 저장된 공연 ID 집합으로 흉내 낸다.
 */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@MockitoSettings(strictness = Strictness.LENIENT)
class KopisPerformanceSyncServiceTest {

    // 월요일 → 오늘 조각 0
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 28);
    private static final LocalDate CHANGED_SINCE = TODAY.minusDays(7);
    // 31일 이내라 구간 하나만 조회한다.
    private static final LocalDate START = TODAY;
    private static final LocalDate END = TODAY.plusDays(5);
    private static final Chunk ONLY_CHUNK = new Chunk(START, END);

    @Mock
    private KopisClient kopisClient;

    @Mock
    private KopisApiThrottle kopisApiThrottle;

    @Mock
    private KopisTheatreSyncService kopisTheatreSyncService;

    @Mock
    private PerformanceRepository performanceRepository;

    @Mock
    private TheatreRepository theatreRepository;

    @Mock
    private KopisPerformanceWriter kopisPerformanceWriter;

    @InjectMocks
    private KopisPerformanceSyncService syncService;

    // "changed:<afterdate>:<구간 시작일>" 또는 "full:<구간 시작일>" → 페이지별 공연 ID
    private final Map<String, List<List<String>>> listings = new HashMap<>();
    // "full:<구간 시작일>:<페이지>"처럼 목록 조회를 실패시킬 위치
    private final Set<String> failingPages = new HashSet<>();
    // DB에 저장된 공연 ID
    private final Set<String> db = new HashSet<>();
    // DB에서 기간이 조회 범위와 겹치는 공연 ID(범위 밖 재검증 대상 후보)
    private final List<String> overlappingInDb = new ArrayList<>();

    @BeforeEach
    void setUp() {
        when(kopisApiThrottle.call(any(), any())).thenAnswer(passThrough());
        when(kopisClient.fetchPerformances(any(), any(), anyInt(), anyInt(), any())).thenAnswer(invocation -> {
            LocalDate chunkStart = invocation.getArgument(0);
            int page = invocation.getArgument(2);
            LocalDate afterDate = invocation.getArgument(4);
            String key = afterDate != null ? "changed:" + afterDate + ":" + chunkStart : "full:" + chunkStart;
            if (failingPages.contains(key + ":" + page)) {
                throw new RestClientException("Request Blocked");
            }
            List<List<String>> pages = listings.getOrDefault(key, List.of());
            return page <= pages.size() ? pages.get(page - 1).stream().map(KopisPerformanceSyncServiceTest::item).toList() : List.of();
        });
        when(kopisClient.fetchPerformanceDetail(anyString()))
                .thenAnswer(invocation -> detail(invocation.getArgument(0)));
        when(performanceRepository.existsByKopisId(anyString()))
                .thenAnswer(invocation -> db.contains(invocation.<String>getArgument(0)));
        when(theatreRepository.findByKopisId("FC1"))
                .thenReturn(Optional.of(Theatre.builder().kopisId("FC1").name("극장").build()));
        when(performanceRepository.findKopisIdsOverlapping(any(), any()))
                .thenAnswer(invocation -> List.copyOf(overlappingInDb));
        when(kopisPerformanceWriter.upsert(any(), any())).thenAnswer(invocation -> {
            String kopisId = invocation.<KopisPerformanceDetailItem>getArgument(0).getMt20id();
            return db.add(kopisId) ? KopisPerformanceWriter.Result.INSERTED : KopisPerformanceWriter.Result.UPDATED;
        });
    }

    @Test
    void 최근_변경된_기존_공연은_상세_조회_1회_후_갱신한다() {
        // given
        String changed = id("CHANGED", false);
        db.add(changed);
        changedListing(START, List.of(changed));
        fullListing(START, List.of(changed));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        verify(kopisClient, times(1)).fetchPerformanceDetail(changed);
        verify(kopisPerformanceWriter, times(1)).upsert(any(), any());
        assertThat(result.updated()).isEqualTo(1);
        assertThat(result.status()).isEqualTo(Status.SUCCESS);
    }

    @Test
    void 새_공연은_변경분과_전체_목록에_모두_있어도_상세_조회_1회만_하고_insert한다() {
        // given
        String newOne = id("NEW", true);
        changedListing(START, List.of(newOne));
        fullListing(START, List.of(newOne));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        verify(kopisClient, times(1)).fetchPerformanceDetail(newOne);
        assertThat(result.inserted()).isEqualTo(1);
        assertThat(result.updated()).isZero();
    }

    @Test
    void 변경되지_않은_기존_공연_중_오늘_조각이_아니면_상세_조회_없이_스킵한다() {
        // given
        String other = id("OTHER", false);
        db.add(other);
        fullListing(START, List.of(other));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        verify(kopisClient, never()).fetchPerformanceDetail(other);
        assertThat(result.skipped()).isEqualTo(1);
        assertThat(result.slice()).isEqualTo(new SliceCounts(0, 0, 0, 0));
    }

    @Test
    void 변경되지_않은_기존_공연_중_오늘_조각이면_상세_조회_후_갱신한다() {
        // given
        String sliced = id("SLICE", true);
        db.add(sliced);
        fullListing(START, List.of(sliced));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        verify(kopisClient, times(1)).fetchPerformanceDetail(sliced);
        assertThat(result.updated()).isEqualTo(1);
        assertThat(result.slice()).isEqualTo(new SliceCounts(1, 0, 1, 0));
    }

    @Test
    void 같은_공연_ID는_요일이_같으면_같은_조각이고_7일_동안_정확히_한_번_조각_대상이_된다() {
        for (int i = 0; i < 1000; i++) {
            String kopisId = "PF" + (200000 + i);

            int daysInSlice = 0;
            for (int day = 0; day < 7; day++) {
                LocalDate date = TODAY.plusDays(day);
                boolean inSlice = KopisPerformanceSyncService.isTodaysSlice(kopisId, date);
                if (inSlice) {
                    daysInSlice++;
                }
                // 다음 주 같은 요일에도 결과가 같다.
                assertThat(KopisPerformanceSyncService.isTodaysSlice(kopisId, date.plusWeeks(1))).isEqualTo(inSlice);
            }
            assertThat(daysInSlice).as(kopisId).isEqualTo(1);
        }
    }

    @Test
    void 변경분에서_처리된_조각_대상은_제외로_세고_나머지_조각_대상은_모두_처리해_대상_합계가_맞는다() {
        // given: 조각 대상 셋(변경분에서 처리됨 / 정상 / 상세 없음)과 조각이 아닌 공연 하나
        String changedSlice = id("CHANGED-SLICE", true);
        String plainSlice = id("PLAIN-SLICE", true);
        String missingSlice = id("MISSING-SLICE", true);
        String other = id("OTHER", false);
        db.addAll(List.of(changedSlice, plainSlice, missingSlice, other));
        when(kopisClient.fetchPerformanceDetail(missingSlice)).thenReturn(null);
        changedListing(START, List.of(changedSlice));
        fullListing(START, List.of(changedSlice, plainSlice, missingSlice, other));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        SliceCounts slice = result.slice();
        assertThat(slice).isEqualTo(new SliceCounts(3, 1, 1, 1));
        assertThat(slice.target()).isEqualTo(slice.excluded() + slice.updated() + slice.failed());
        verify(kopisClient, times(1)).fetchPerformanceDetail(changedSlice);
        verify(kopisClient, times(1)).fetchPerformanceDetail(plainSlice);
        verify(kopisClient, times(1)).fetchPerformanceDetail(missingSlice);
        verify(kopisClient, never()).fetchPerformanceDetail(other);
        assertThat(result.updated()).isEqualTo(2);
        assertThat(result.failed()).isEqualTo(1);
    }

    @Test
    void 같은_공연이_여러_구간에_나와도_상세_조회와_저장은_1회만_한다() {
        // given: 구간 2개(31일 + 10일)
        LocalDate end = START.plusDays(40);
        LocalDate secondChunk = START.plusDays(31);
        String longRunNew = id("LONG-NEW", true);
        String longRunChanged = id("LONG-CHANGED", false);
        db.add(longRunChanged);
        changedListing(START, List.of(longRunChanged));
        changedListing(secondChunk, List.of(longRunChanged));
        fullListing(START, List.of(longRunNew, longRunChanged));
        fullListing(secondChunk, List.of(longRunNew, longRunChanged));

        // when
        KopisSyncResult result = syncService.sync(daily(START, end));

        // then
        verify(kopisClient, times(1)).fetchPerformanceDetail(longRunNew);
        verify(kopisClient, times(1)).fetchPerformanceDetail(longRunChanged);
        verify(kopisPerformanceWriter, times(2)).upsert(any(), any());
        assertThat(result.inserted()).isEqualTo(1);
        assertThat(result.updated()).isEqualTo(1);
    }

    @Test
    void insert만_모드는_변경분을_조회하지_않고_기존_공연을_한_건도_조회하거나_수정하지_않는다() {
        // given: 오늘 조각인 기존 공연, 조각이 아닌 기존 공연, 새 공연
        String sliced = id("SLICE", true);
        String other = id("OTHER", false);
        String newOne = id("NEW", true);
        db.addAll(List.of(sliced, other));
        fullListing(START, List.of(sliced, other, newOne));

        // when
        KopisSyncResult result = syncService.sync(KopisSyncRequest.insertOnly(START, END));

        // then
        verify(kopisClient, never()).fetchPerformances(any(), any(), anyInt(), anyInt(), notNull());
        verify(kopisClient, never()).fetchPerformanceDetail(sliced);
        verify(kopisClient, never()).fetchPerformanceDetail(other);
        verify(kopisPerformanceWriter, times(1)).upsert(argThat(detail -> detail.getMt20id().equals(newOne)), any());
        assertThat(result.inserted()).isEqualTo(1);
        assertThat(result.updated()).isZero();
        assertThat(result.skipped()).isEqualTo(2);
        assertThat(result.slice()).isEqualTo(new SliceCounts(0, 0, 0, 0));
        assertThat(result.listed()).isEqualTo(new ListedCounts(3, 3, 0, 0, true));
        assertThat(result.status()).isEqualTo(Status.SUCCESS);
    }

    @Test
    void KOPIS_호출이_실패하면_ABORTED이고_중단된_단계와_구간과_페이지가_결과에_담긴다() {
        // given: 전체 목록 2페이지 조회가 재시도 끝에 실패
        String first = id("FIRST", false);
        fullListing(START, List.of(first), List.of(id("SECOND", false)));
        failingPages.add("full:" + START + ":2");

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.abort().phase()).isEqualTo(Phase.FULL_LIST);
        assertThat(result.abort().chunk()).isEqualTo(ONLY_CHUNK);
        assertThat(result.abort().page()).isEqualTo(2);
        assertThat(result.abort().reason()).contains("Request Blocked");
        assertThat(result.inserted()).isEqualTo(1);
    }

    @Test
    void 중단_신호가_오면_다음_공연으로_넘어가지_않고_실행을_멈춘다() {
        // given
        String first = id("FIRST", false);
        String second = id("SECOND", false);
        fullListing(START, List.of(first, second));
        when(kopisClient.fetchPerformanceDetail(first))
                .thenThrow(new KopisSyncAbortedException("인터럽트", new InterruptedException()));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.abort().reason()).isEqualTo("인터럽트");
        verify(performanceRepository, never()).existsByKopisId(second);
        verify(kopisClient, never()).fetchPerformanceDetail(second);
    }

    @Test
    void 실행_시간_한도가_지나면_다음_KOPIS_호출을_시작하지_않고_ABORTED로_끝난다() {
        // given: 실제 스로틀과 시계로 실행하고, 첫 공연을 저장하는 사이 한도가 지나간다.
        MutableClock clock = new MutableClock(Instant.parse("2026-09-27T19:00:00Z"), ZoneOffset.UTC);
        KopisPerformanceSyncService service = serviceWithRealThrottle();
        String first = id("FIRST", false);
        String second = id("SECOND", false);
        fullListing(START, List.of(first, second));
        passTimeOnFirstSave(clock, first, Duration.ofMinutes(111));

        // when
        KopisSyncResult result = service.sync(daily(START, END, TODAY, KopisSyncDeadline.after(clock, Duration.ofMinutes(110))));

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.abort().reason()).contains("실행 시간 한도(110분)");
        assertThat(result.inserted()).isEqualTo(1);
        verify(kopisClient, never()).fetchPerformanceDetail(second);
    }

    @Test
    void 한도로_중단된_다음_날_실행에서_처리하지_못한_최근_변경분과_새_공연이_반영된다() {
        // given: 두 날 모두 조각이 아닌 기존 공연 둘이 최근 변경됐고, 새 공연이 하나 있다.
        LocalDate tomorrow = TODAY.plusDays(1);
        String changedA = id("CHANGED-A", false, tomorrow);
        String changedB = id("CHANGED-B", false, tomorrow);
        String newOne = id("NEW", false, tomorrow);
        db.addAll(List.of(changedA, changedB));
        MutableClock clock = new MutableClock(Instant.parse("2026-09-27T19:00:00Z"), ZoneOffset.UTC);
        KopisPerformanceSyncService service = serviceWithRealThrottle();
        passTimeOnFirstSave(clock, changedA, Duration.ofMinutes(111));
        for (LocalDate day : List.of(TODAY, tomorrow)) {
            listings.put("changed:" + day.minusDays(7) + ":" + START, List.of(List.of(changedA, changedB)));
        }
        fullListing(START, List.of(changedA, changedB, newOne));

        // 첫날: A를 갱신한 뒤 한도에 걸려 B와 새 공연을 처리하지 못한다.
        KopisSyncResult first = service.sync(daily(START, END, TODAY, KopisSyncDeadline.after(clock, Duration.ofMinutes(110))));
        assertThat(first.status()).isEqualTo(Status.ABORTED);
        assertThat(db).doesNotContain(newOne);
        verify(kopisClient, never()).fetchPerformanceDetail(changedB);

        // when: 다음 날 새 한도로 다시 실행한다.
        clock.advance(Duration.ofHours(22));
        KopisSyncResult next = service.sync(daily(START, END, tomorrow, KopisSyncDeadline.after(clock, Duration.ofMinutes(110))));

        // then
        assertThat(next.status()).isEqualTo(Status.SUCCESS);
        verify(kopisClient, times(1)).fetchPerformanceDetail(changedB);
        assertThat(db).contains(newOne);
        assertThat(next.inserted()).isEqualTo(1);
        assertThat(next.updated()).isEqualTo(2);
    }

    @Test
    void 전체_목록이_페이지_상한에_걸리면_PARTIAL이고_단계와_구간과_페이지가_결과에_담긴다() {
        // given: 상한(50) 다음 페이지에도 데이터가 있다.
        fullListing(START, existingPages("FULL", 51));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.PARTIAL);
        assertThat(result.pageLimits()).containsExactly(new PageLimit(Phase.FULL_LIST, ONLY_CHUNK, 50));
        assertThat(result.skipped()).isEqualTo(50); // 51페이지는 처리하지 않는다.
        assertThat(result.listed().complete()).isFalse();
        verify(kopisClient, never()).fetchPerformances(eq(START), eq(END), eq(52), anyInt(), any());
    }

    @Test
    void 변경분_목록이_페이지_상한에_걸리면_PARTIAL이고_변경분_단계로_결과에_담긴다() {
        // given
        changedPages(START, existingPages("CHANGED", 51));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.PARTIAL);
        assertThat(result.pageLimits()).containsExactly(new PageLimit(Phase.CHANGED, ONLY_CHUNK, 50));
        assertThat(result.updated()).isEqualTo(50); // 51페이지는 처리하지 않는다.
        assertThat(result.listed().complete()).isTrue(); // 전체 목록은 끝까지 봤다.
        verify(kopisClient, never()).fetchPerformances(eq(START), eq(END), eq(52), anyInt(), notNull());
    }

    @Test
    void 같은_구간에서_변경분과_전체_목록이_모두_상한에_걸리면_단계별로_따로_남는다() {
        // given
        changedPages(START, existingPages("CHANGED", 51));
        fullListing(START, existingPages("FULL", 51));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.PARTIAL);
        assertThat(result.pageLimits()).containsExactly(
                new PageLimit(Phase.CHANGED, ONLY_CHUNK, 50),
                new PageLimit(Phase.FULL_LIST, ONLY_CHUNK, 50));
    }

    @Test
    void 목록_처리_중_DB_존재_확인이_실패하면_예외를_밖으로_던지지_않고_ABORTED로_정리한다() {
        // given: DB 접속 오류
        String first = id("FIRST", false);
        String second = id("SECOND", false);
        fullListing(START, List.of(first, second));
        when(performanceRepository.existsByKopisId(first))
                .thenThrow(new DataAccessResourceFailureException("Connection refused"));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.abort().phase()).isEqualTo(Phase.FULL_LIST);
        assertThat(result.abort().chunk()).isEqualTo(ONLY_CHUNK);
        assertThat(result.abort().page()).isEqualTo(1);
        assertThat(result.abort().reason()).contains("Connection refused");
        assertThat(result.listed()).isEqualTo(new ListedCounts(1, 0, 0, 1, false));
        verify(kopisClient, never()).fetchPerformanceDetail(anyString());
        verify(performanceRepository, never()).existsByKopisId(second);
    }

    @Test
    void 목록_처리_중_DB_조회가_접속_외_이유로_실패해도_ABORTED로_정리한다() {
        // given
        String first = id("FIRST", false);
        fullListing(START, List.of(first));
        when(performanceRepository.existsByKopisId(first))
                .thenThrow(new InvalidDataAccessResourceUsageException("relation \"performances\" does not exist"));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.abort().reason()).contains("performances");
    }

    @Test
    void 저장_중_DB에_접속할_수_없으면_공연_1건_실패로_세지_않고_ABORTED로_멈춘다() {
        // given
        String first = id("FIRST", false);
        String second = id("SECOND", false);
        fullListing(START, List.of(first, second));
        doThrow(new CannotCreateTransactionException("Could not open JPA EntityManager for transaction"))
                .when(kopisPerformanceWriter).upsert(argThat(detail -> detail.getMt20id().equals(first)), any());

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.failed()).isZero();
        assertThat(result.abort().reason()).contains("Could not open JPA EntityManager");
        verify(kopisClient, never()).fetchPerformanceDetail(second);
    }

    @Test
    void 저장_중_DB_커넥션을_얻지_못해도_ABORTED로_멈춘다() {
        // given
        String first = id("FIRST", false);
        String second = id("SECOND", false);
        fullListing(START, List.of(first, second));
        doThrow(new DataAccessResourceFailureException("Unable to acquire JDBC Connection"))
                .when(kopisPerformanceWriter).upsert(argThat(detail -> detail.getMt20id().equals(first)), any());

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.failed()).isZero();
        verify(kopisClient, never()).fetchPerformanceDetail(second);
    }

    @Test
    void 마지막_페이지_번호가_딱_상한이어도_데이터가_끝났으면_상한에_걸린_것으로_보지_않는다() {
        // given: 정확히 50페이지까지 데이터가 있다.
        fullListing(START, existingPages("FULL", 50));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.SUCCESS);
        assertThat(result.pageLimits()).isEmpty();
        assertThat(result.skipped()).isEqualTo(50);
    }

    @Test
    void 공연_1건_저장이_실패하면_그_건만_실패로_세고_나머지는_계속해_PARTIAL로_끝난다() {
        // given
        String first = id("FIRST", false);
        String broken = id("BROKEN", false);
        String third = id("THIRD", false);
        fullListing(START, List.of(first, broken, third));
        doThrow(new DataIntegrityViolationException("value too long"))
                .when(kopisPerformanceWriter).upsert(argThat(detail -> detail.getMt20id().equals(broken)), any());

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.PARTIAL);
        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.inserted()).isEqualTo(2);
        assertThat(result.listed()).isEqualTo(new ListedCounts(3, 2, 1, 0, true));
        verify(kopisClient).fetchPerformanceDetail(third);
    }

    @Test
    void 변경분_갱신에서_저장에_실패해도_원래_DB에_있던_공연은_목록_기준_DB에_있음으로_센다() {
        // given: 기존 공연과 새 공연이 변경분 목록에서 모두 실패하고, 전체 목록에도 나온다.
        String existing = id("EXISTING", false);
        String newOne = id("NEW", false);
        db.add(existing);
        changedListing(START, List.of(existing, newOne));
        fullListing(START, List.of(existing, newOne));
        doThrow(new DataIntegrityViolationException("value too long"))
                .when(kopisPerformanceWriter).upsert(any(), any());

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then: 상세 조회는 각 1회만, 목록 기준으로 새 공연만 DB에 없다.
        verify(kopisClient, times(1)).fetchPerformanceDetail(existing);
        verify(kopisClient, times(1)).fetchPerformanceDetail(newOne);
        assertThat(result.failed()).isEqualTo(2);
        assertThat(result.listed()).isEqualTo(new ListedCounts(2, 1, 1, 0, true));
    }

    @Test
    void 종료_요약은_결과_상태에_따라_로그_레벨이_다르다(CapturedOutput output) {
        // given: 성공 1회, 저장 실패로 PARTIAL 1회, KOPIS 실패로 ABORTED 1회
        String ok = id("OK", false);
        fullListing(START, List.of(ok));
        syncService.sync(daily());

        String broken = id("BROKEN", false);
        fullListing(START, List.of(broken));
        doThrow(new DataIntegrityViolationException("value too long"))
                .when(kopisPerformanceWriter).upsert(argThat(detail -> detail.getMt20id().equals(broken)), any());
        syncService.sync(daily());

        failingPages.add("full:" + START + ":1");
        syncService.sync(daily());

        // then
        List<String> summaries = output.getOut().lines().filter(line -> line.contains("KOPIS 공연 동기화 종료")).toList();
        assertThat(summaries).hasSize(3);
        assertThat(summaries.get(0)).contains("INFO").contains("상태: SUCCESS");
        assertThat(summaries.get(1)).contains("WARN").contains("상태: PARTIAL");
        assertThat(summaries.get(2)).contains("ERROR").contains("상태: ABORTED");
    }

    @Test
    void 공연_1건의_데이터_오류는_그_건만_건너뛰고_다음_공연을_계속_처리한다() {
        // given
        String first = id("FIRST", false);
        String second = id("SECOND", false);
        fullListing(START, List.of(first, second));
        when(kopisClient.fetchPerformanceDetail(first)).thenThrow(new IllegalArgumentException("예상 밖 날짜 형식"));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        verify(kopisClient).fetchPerformanceDetail(second);
        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.inserted()).isEqualTo(1);
    }

    @Test
    void 모두_정상이면_SUCCESS다() {
        // given
        String changed = id("CHANGED", false);
        String sliced = id("SLICE", true);
        String other = id("OTHER", false);
        String newOne = id("NEW", false);
        db.addAll(List.of(changed, sliced, other));
        changedListing(START, List.of(changed));
        fullListing(START, List.of(changed, sliced, other, newOne));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.SUCCESS);
        assertThat(result.abort()).isNull();
        assertThat(result.pageLimits()).isEmpty();
        assertThat(result.inserted()).isEqualTo(1);
        assertThat(result.updated()).isEqualTo(2);
        assertThat(result.skipped()).isEqualTo(1);
        assertThat(result.failed()).isZero();
        assertThat(result.listed()).isEqualTo(new ListedCounts(4, 4, 0, 0, true));
    }

    @Test
    void 범위_안에_있던_공연이_목록에서_빠지면_ID로_재조회해_갱신한다() {
        // given: DB에서는 기간이 범위와 겹치지만 KOPIS 목록에는 없다(일정이 범위 밖으로 연기됨).
        String moved = id("MOVED", false);
        String listed = id("LISTED", false);
        db.addAll(List.of(moved, listed));
        overlappingInDb.addAll(List.of(moved, listed));
        fullListing(START, List.of(listed));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        verify(performanceRepository).findKopisIdsOverlapping(START, END);
        verify(kopisClient, times(1)).fetchPerformanceDetail(moved);
        verify(kopisPerformanceWriter).upsert(argThat(detail -> detail.getMt20id().equals(moved)), any());
        assertThat(result.recheck()).isEqualTo(new RecheckCounts(1, 1, 0, 0));
        assertThat(result.updated()).isEqualTo(1);
        assertThat(result.status()).isEqualTo(Status.SUCCESS);
    }

    @Test
    void 목록에_있던_공연은_범위_밖_재검증_대상이_아니다() {
        // given
        String listedA = id("LISTED-A", false);
        String listedB = id("LISTED-B", false);
        db.addAll(List.of(listedA, listedB));
        overlappingInDb.addAll(List.of(listedA, listedB));
        fullListing(START, List.of(listedA, listedB));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        verify(kopisClient, never()).fetchPerformanceDetail(anyString());
        assertThat(result.recheck()).isEqualTo(new RecheckCounts(0, 0, 0, 0));
    }

    @Test
    void 변경분_갱신에서_이미_조회한_공연은_목록에_없어도_다시_조회하지_않는다() {
        // given: 변경분 목록에는 있고 전체 목록에는 없다.
        String changed = id("CHANGED", false);
        db.add(changed);
        overlappingInDb.add(changed);
        changedListing(START, List.of(changed));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        verify(kopisClient, times(1)).fetchPerformanceDetail(changed);
        assertThat(result.recheck()).isEqualTo(new RecheckCounts(0, 0, 0, 0));
    }

    @Test
    void insert만_모드는_목록에서_빠진_공연이_있어도_재검증하지_않는다() {
        // given
        String moved = id("MOVED", false);
        db.add(moved);
        overlappingInDb.add(moved);

        // when
        KopisSyncResult result = syncService.sync(KopisSyncRequest.insertOnly(START, END));

        // then
        verify(performanceRepository, never()).findKopisIdsOverlapping(any(), any());
        verify(kopisClient, never()).fetchPerformanceDetail(anyString());
        verify(kopisPerformanceWriter, never()).upsert(any(), any());
        assertThat(result.recheck()).isNull();
    }

    @Test
    void 앞_단계가_중단되면_범위_밖_재검증을_하지_않는다() {
        // given
        String moved = id("MOVED", false);
        db.add(moved);
        overlappingInDb.add(moved);
        failingPages.add("full:" + START + ":1");

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.abort().phase()).isEqualTo(Phase.FULL_LIST);
        assertThat(result.recheck()).isNull();
        verify(performanceRepository, never()).findKopisIdsOverlapping(any(), any());
        verify(kopisClient, never()).fetchPerformanceDetail(moved);
    }

    @Test
    void 페이지_상한에_걸리면_범위_밖_재검증을_하지_않는다() {
        // given
        String moved = id("MOVED", false);
        db.add(moved);
        overlappingInDb.add(moved);
        fullListing(START, existingPages("FULL", 51));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.PARTIAL);
        assertThat(result.recheck()).isNull();
        verify(performanceRepository, never()).findKopisIdsOverlapping(any(), any());
        verify(kopisClient, never()).fetchPerformanceDetail(moved);
    }

    @Test
    void 재검증_중_KOPIS_재시도가_소진되면_최종_결과는_ABORTED이고_처리_중이던_공연이_담긴다() {
        // given: 앞 단계는 정상이고 재검증 첫 공연에서 실패한다.
        String movedA = id("MOVED-A", false);
        String movedB = id("MOVED-B", false);
        db.addAll(List.of(movedA, movedB));
        overlappingInDb.addAll(List.of(movedB, movedA));
        when(kopisClient.fetchPerformanceDetail(movedA)).thenThrow(new RestClientException("Request Blocked"));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.abort().phase()).isEqualTo(Phase.RECHECK);
        assertThat(result.abort().chunk()).isNull();
        assertThat(result.abort().page()).isNull();
        assertThat(result.abort().kopisId()).isEqualTo(movedA);
        assertThat(result.abort().reason()).contains("Request Blocked");
        verify(kopisClient, never()).fetchPerformanceDetail(movedB);
    }

    @Test
    void 재검증_중_개별_저장이_실패하면_최종_결과는_PARTIAL이고_나머지는_계속한다() {
        // given
        String movedA = id("MOVED-A", false);
        String movedB = id("MOVED-B", false);
        db.addAll(List.of(movedA, movedB));
        overlappingInDb.addAll(List.of(movedA, movedB));
        doThrow(new DataIntegrityViolationException("value too long"))
                .when(kopisPerformanceWriter).upsert(argThat(detail -> detail.getMt20id().equals(movedA)), any());

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.PARTIAL);
        assertThat(result.recheck()).isEqualTo(new RecheckCounts(2, 1, 0, 1));
        assertThat(result.failed()).isEqualTo(1);
        verify(kopisClient).fetchPerformanceDetail(movedB);
    }

    @Test
    void 재검증에서_KOPIS_상세가_없으면_삭제하지_않고_로그만_남긴다() {
        // given
        String gone = id("GONE", false);
        db.add(gone);
        overlappingInDb.add(gone);
        when(kopisClient.fetchPerformanceDetail(gone)).thenReturn(null);

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then: 실패로 세지 않고, 저장·삭제를 하지 않는다.
        assertThat(result.status()).isEqualTo(Status.SUCCESS);
        assertThat(result.recheck()).isEqualTo(new RecheckCounts(1, 0, 1, 0));
        assertThat(result.failed()).isZero();
        verify(kopisPerformanceWriter, never()).upsert(any(), any());
        verify(performanceRepository).findKopisIdsOverlapping(START, END);
        verifyNoMoreInteractions(performanceRepository); // delete 계열 호출이 없다.
    }

    @Test
    void 재검증_대상_조회가_실패하면_재검증_단계에서_ABORTED로_정리한다() {
        // given
        when(performanceRepository.findKopisIdsOverlapping(any(), any()))
                .thenThrow(new DataAccessResourceFailureException("Connection refused"));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.abort().phase()).isEqualTo(Phase.RECHECK);
        assertThat(result.abort().kopisId()).isNull();
    }

    @Test
    void 새_공연의_상세_조회_중_중단되면_그_공연은_DB에_있음이_아니라_미확인으로_센다() {
        // given: 기존 공연 하나 다음에 새 공연이 나오고, 새 공연 상세 조회 중 차단이 풀리지 않는다.
        String existing = id("EXISTING", false);
        String newOne = id("NEW", false);
        db.add(existing);
        fullListing(START, List.of(existing, newOne));
        when(kopisClient.fetchPerformanceDetail(newOne))
                .thenThrow(new KopisSyncAbortedException("실행 시간 한도(110분)가 지나 새 KOPIS 호출을 시작하지 않습니다.", null));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.listed()).isEqualTo(new ListedCounts(2, 1, 0, 1, false));
        assertThat(db).doesNotContain(newOne);
    }

    @Test
    void 조각_재검증_중_중단돼도_존재를_확인한_기존_공연은_DB에_있음으로_센다() {
        // given
        String sliced = id("SLICE", true);
        db.add(sliced);
        fullListing(START, List.of(sliced));
        when(kopisClient.fetchPerformanceDetail(sliced)).thenThrow(new RestClientException("Request Blocked"));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.listed()).isEqualTo(new ListedCounts(1, 1, 0, 0, false));
    }

    @Test
    void KOPIS_키_오류면_첫_호출_뒤_더_호출하지_않고_ABORTED이며_사유에_코드와_메시지가_남는다() {
        // given: 첫 목록 조회부터 키 오류
        doThrow(new KopisApiErrorException("공연목록", "02", "SERVICE KEY IS NOT REGISTERED ERROR"))
                .when(kopisClient).fetchPerformances(any(), any(), anyInt(), anyInt(), any());

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.abort().phase()).isEqualTo(Phase.CHANGED);
        assertThat(result.abort().reason()).contains("returncode=02").contains("SERVICE KEY IS NOT REGISTERED ERROR");
        assertThat(result.pageLimits()).isEmpty();
        assertThat(result.failed()).isZero();
        verify(kopisClient, times(1)).fetchPerformances(any(), any(), anyInt(), anyInt(), any());
        verify(kopisClient, never()).fetchPerformanceDetail(anyString());
    }

    @Test
    void 공연_처리_중_KOPIS_오류_응답이면_공연_1건_실패가_아니라_실행_중단이다() {
        // given: 목록은 정상이고, 상세 조회에서 키 오류(예: 실행 도중 키가 만료)
        String first = id("FIRST", false);
        String second = id("SECOND", false);
        fullListing(START, List.of(first, second));
        when(kopisClient.fetchPerformanceDetail(first))
                .thenThrow(new KopisApiErrorException("공연상세 " + first, "02", "SERVICE KEY IS NOT REGISTERED ERROR"));

        // when
        KopisSyncResult result = syncService.sync(daily());

        // then
        assertThat(result.status()).isEqualTo(Status.ABORTED);
        assertThat(result.failed()).isZero();
        assertThat(result.abort().kopisId()).isEqualTo(first);
        verify(kopisClient, never()).fetchPerformanceDetail(second);
    }

    private static KopisSyncRequest daily() {
        return daily(START, END);
    }

    private static KopisSyncRequest daily(LocalDate start, LocalDate end) {
        return daily(start, end, TODAY, KopisSyncDeadline.none());
    }

    private static KopisSyncRequest daily(LocalDate start, LocalDate end, LocalDate today, KopisSyncDeadline deadline) {
        return KopisSyncRequest.daily(start, end, today.minusDays(7), today, deadline);
    }

    private KopisPerformanceSyncService serviceWithRealThrottle() {
        return new KopisPerformanceSyncService(kopisClient, new KopisApiThrottle(), kopisTheatreSyncService,
                performanceRepository, theatreRepository, kopisPerformanceWriter);
    }

    /** 해당 공연을 처음 저장하는 동안 시간이 흐른 것처럼 시계를 돌린다(두 번째 저장부터는 그대로). */
    private void passTimeOnFirstSave(MutableClock clock, String kopisId, Duration duration) {
        boolean[] passed = {false};
        doAnswer(invocation -> {
            String id = invocation.<KopisPerformanceDetailItem>getArgument(0).getMt20id();
            if (id.equals(kopisId) && !passed[0]) {
                passed[0] = true;
                clock.advance(duration);
            }
            return db.add(id) ? KopisPerformanceWriter.Result.INSERTED : KopisPerformanceWriter.Result.UPDATED;
        }).when(kopisPerformanceWriter).upsert(any(), any());
    }

    private void changedListing(LocalDate chunkStart, List<String> ids) {
        listings.put("changed:" + CHANGED_SINCE + ":" + chunkStart, List.of(ids));
    }

    private void changedPages(LocalDate chunkStart, List<List<String>> pages) {
        listings.put("changed:" + CHANGED_SINCE + ":" + chunkStart, pages);
    }

    @SafeVarargs
    private void fullListing(LocalDate chunkStart, List<String>... pages) {
        fullListing(chunkStart, List.of(pages));
    }

    private void fullListing(LocalDate chunkStart, List<List<String>> pages) {
        listings.put("full:" + chunkStart, pages);
    }

    /** 페이지마다 DB에 이미 있고 오늘 조각이 아닌 공연 1건씩. */
    private List<List<String>> existingPages(String prefix, int pageCount) {
        List<List<String>> pages = new ArrayList<>();
        for (int page = 1; page <= pageCount; page++) {
            String kopisId = id(prefix + "-PAGE" + page + "-", false);
            db.add(kopisId);
            pages.add(List.of(kopisId));
        }
        return pages;
    }

    /** 오늘 조각 여부가 원하는 값인 공연 ID를 만든다. */
    private static String id(String prefix, boolean inTodaysSlice) {
        return id(prefix, inTodaysSlice, TODAY);
    }

    /** 오늘과 (주어진) 다른 날 모두 조각 여부가 원하는 값인 공연 ID를 만든다. */
    private static String id(String prefix, boolean inSlice, LocalDate otherDay) {
        if (inSlice && !otherDay.equals(TODAY)) {
            throw new IllegalArgumentException("요일이 다른 두 날의 조각에 동시에 속하는 공연은 없다.");
        }
        for (int i = 0; ; i++) {
            String kopisId = "PF-" + prefix + i;
            if (KopisPerformanceSyncService.isTodaysSlice(kopisId, TODAY) == inSlice
                    && KopisPerformanceSyncService.isTodaysSlice(kopisId, otherDay) == inSlice) {
                return kopisId;
            }
        }
    }

    private static Answer<Object> passThrough() {
        return invocation -> invocation.<Supplier<?>>getArgument(0).get();
    }

    private static KopisPerformanceItem item(String mt20id) {
        KopisPerformanceItem item = new KopisPerformanceItem();
        ReflectionTestUtils.setField(item, "mt20id", mt20id);
        return item;
    }

    private static KopisPerformanceDetailItem detail(String mt20id) {
        KopisPerformanceDetailItem detail = new KopisPerformanceDetailItem();
        ReflectionTestUtils.setField(detail, "mt20id", mt20id);
        ReflectionTestUtils.setField(detail, "mt10id", "FC1");
        return detail;
    }
}
