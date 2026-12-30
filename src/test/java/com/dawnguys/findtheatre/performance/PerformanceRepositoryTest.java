package com.dawnguys.findtheatre.performance;

import static org.assertj.core.api.Assertions.assertThat;

import com.dawnguys.findtheatre.performance.dto.TheatrePerformanceCount;
import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.ActiveProfiles;

/**
 * 테스트 전용 DB에서 쿼리 조건을 검증한다. 만든 데이터는 테스트가 직접 지운다.
 */
@SpringBootTest
@ActiveProfiles({ "local", "test" })
class PerformanceRepositoryTest {

    private static final LocalDate RANGE_START = LocalDate.of(2026, 10, 1);
    private static final LocalDate RANGE_END = LocalDate.of(2026, 10, 31);

    @Autowired
    private PerformanceRepository performanceRepository;

    @Autowired
    private TheatreRepository theatreRepository;

    private Theatre theatre;
    private final List<Performance> saved = new ArrayList<>();
    private final List<Theatre> extraTheatres = new ArrayList<>();

    @BeforeEach
    void setUp() {
        theatre = theatreRepository.save(Theatre.builder().kopisId("FC-REPO-TEST").name("극장").build());
    }

    @AfterEach
    void tearDown() {
        performanceRepository.deleteAll(saved);
        theatreRepository.delete(theatre);
        theatreRepository.deleteAll(extraTheatres);
    }

    @Test
    void 기간이_조회_범위와_하루라도_겹치는_공연만_찾는다() {
        // given
        save("PF-ENDS-ON-START", LocalDate.of(2026, 9, 1), RANGE_START);
        save("PF-STARTS-ON-END", RANGE_END, LocalDate.of(2026, 11, 30));
        save("PF-COVERS", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 31));
        save("PF-INSIDE", LocalDate.of(2026, 10, 10), LocalDate.of(2026, 10, 12));
        save("PF-ENDS-BEFORE", LocalDate.of(2026, 9, 1), RANGE_START.minusDays(1));
        save("PF-MOVED-AFTER", RANGE_END.plusDays(1), LocalDate.of(2026, 11, 30));
        save("PF-NO-DATES", null, null);

        // when
        List<String> kopisIds = performanceRepository.findKopisIdsOverlapping(RANGE_START, RANGE_END);

        // then
        assertThat(kopisIds).containsExactlyInAnyOrder("PF-ENDS-ON-START", "PF-STARTS-ON-END", "PF-COVERS",
                "PF-INSIDE");
    }

    @Test
    void 오픈런_공연도_종료일이_지나면_기본_목록에서_제외된다() {
        // given: openRun=true여도 endDate가 지났으면 종료로 간주한다
        // (2026-10-02 정책, PerformanceStatus.isEnded 참고 — openRun+종료일 경과 데이터가
        // 실제로는 종료된 공연으로 확인되어, openRun 여부와 무관하게 endDate만으로 판단하기로 함)
        LocalDate today = PerformanceStatus.today();
        save("PF-OPENRUN-STALE-END", today.minusDays(100), today.minusDays(1), true);
        save("PF-ENDED", today.minusDays(10), today.minusDays(1), false);

        // when
        Page<Performance> page = performanceRepository.findAllExcludingEnded(today, Pageable.unpaged());
        List<String> kopisIds = page.getContent().stream().map(Performance::getKopisId).toList();

        // then
        assertThat(kopisIds).doesNotContain("PF-OPENRUN-STALE-END", "PF-ENDED");
    }

    @Test
    void 종료일이_없거나_오늘_이후인_공연은_기본_목록에_나온다() {
        // given
        LocalDate today = PerformanceStatus.today();
        save("PF-ONGOING", today.minusDays(5), today.plusDays(5), false);
        save("PF-NO-END-DATE", today.minusDays(5), null, false);

        // when
        Page<Performance> page = performanceRepository.findAllExcludingEnded(today, Pageable.unpaged());
        List<String> kopisIds = page.getContent().stream().map(Performance::getKopisId).toList();

        // then
        assertThat(kopisIds).contains("PF-ONGOING", "PF-NO-END-DATE");
    }

    @Test
    void 극장별로_종료되지_않은_공연만_센다() {
        // given: 종료일이 오늘이거나 없거나 시작 전인 공연은 세고, 종료일이 어제인 공연은 세지 않는다
        LocalDate today = PerformanceStatus.today();
        save("PF-CNT-ONGOING", today.minusDays(5), today.plusDays(5));
        save("PF-CNT-ENDS-TODAY", today.minusDays(5), today);
        save("PF-CNT-NO-END-DATE", today.minusDays(5), null);
        save("PF-CNT-UPCOMING", today.plusDays(10), today.plusDays(20));
        save("PF-CNT-ENDED", today.minusDays(10), today.minusDays(1));
        save("PF-CNT-OPENRUN-STALE-END", today.minusDays(100), today.minusDays(1), true);

        // when
        Map<Long, Long> counts = countByTheatreId(List.of(theatre.getId()), today);

        // then
        assertThat(counts).containsEntry(theatre.getId(), 4L);
    }

    @Test
    void 여러_극장을_한_번에_세고_셀_공연이_없는_극장은_결과에_나오지_않는다() {
        // given
        LocalDate today = PerformanceStatus.today();
        Theatre other = saveTheatre("FC-REPO-TEST-OTHER");
        Theatre onlyEnded = saveTheatre("FC-REPO-TEST-ENDED");
        Theatre empty = saveTheatre("FC-REPO-TEST-EMPTY");
        save("PF-CNT-A1", today.minusDays(1), today.plusDays(1));
        save(other, "PF-CNT-B1", today.minusDays(1), today.plusDays(1), false);
        save(other, "PF-CNT-B2", today.plusDays(3), null, false);
        save(onlyEnded, "PF-CNT-C1", today.minusDays(10), today.minusDays(1), false);

        // when
        Map<Long, Long> counts = countByTheatreId(
                List.of(theatre.getId(), other.getId(), onlyEnded.getId(), empty.getId()), today);

        // then: 종료된 공연만 있는 극장과 공연이 없는 극장은 결과에 없다(부르는 쪽에서 0으로 본다)
        assertThat(counts).containsOnly(Map.entry(theatre.getId(), 1L), Map.entry(other.getId(), 2L));
    }

    @Test
    void 조회한_극장_id에_없는_극장의_공연은_세지_않는다() {
        // given
        LocalDate today = PerformanceStatus.today();
        Theatre other = saveTheatre("FC-REPO-TEST-OTHER");
        save("PF-CNT-A1", today.minusDays(1), today.plusDays(1));
        save(other, "PF-CNT-B1", today.minusDays(1), today.plusDays(1), false);

        // when
        Map<Long, Long> counts = countByTheatreId(List.of(theatre.getId()), today);

        // then
        assertThat(counts).containsOnlyKeys(theatre.getId());
    }

    private Map<Long, Long> countByTheatreId(List<Long> theatreIds, LocalDate today) {
        return performanceRepository.countNotEndedByTheatreIds(theatreIds, today).stream()
                .collect(Collectors.toMap(TheatrePerformanceCount::theatreId,
                        TheatrePerformanceCount::performanceCount));
    }

    private Theatre saveTheatre(String kopisId) {
        Theatre created = theatreRepository.save(Theatre.builder().kopisId(kopisId).name(kopisId).build());
        extraTheatres.add(created);
        return created;
    }

    private void save(String kopisId, LocalDate startDate, LocalDate endDate) {
        save(kopisId, startDate, endDate, false);
    }

    private void save(String kopisId, LocalDate startDate, LocalDate endDate, boolean openRun) {
        save(theatre, kopisId, startDate, endDate, openRun);
    }

    private void save(Theatre target, String kopisId, LocalDate startDate, LocalDate endDate, boolean openRun) {
        saved.add(performanceRepository.save(Performance.builder()
                .kopisId(kopisId)
                .name(kopisId)
                .startDate(startDate)
                .endDate(endDate)
                .openRun(openRun)
                .theatre(target)
                .build()));
    }
}