package com.dawnguys.findtheatre.performance;

import static org.assertj.core.api.Assertions.assertThat;

import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * 테스트 전용 DB에서 쿼리 조건을 검증한다. 만든 데이터는 테스트가 직접 지운다.
 */
@SpringBootTest
@ActiveProfiles({"local", "test"})
class PerformanceRepositoryTest {

    private static final LocalDate RANGE_START = LocalDate.of(2026, 10, 1);
    private static final LocalDate RANGE_END = LocalDate.of(2026, 10, 31);

    @Autowired
    private PerformanceRepository performanceRepository;

    @Autowired
    private TheatreRepository theatreRepository;

    private Theatre theatre;
    private final List<Performance> saved = new ArrayList<>();

    @BeforeEach
    void setUp() {
        theatre = theatreRepository.save(Theatre.builder().kopisId("FC-REPO-TEST").name("극장").build());
    }

    @AfterEach
    void tearDown() {
        performanceRepository.deleteAll(saved);
        theatreRepository.delete(theatre);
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
        assertThat(kopisIds).containsExactlyInAnyOrder("PF-ENDS-ON-START", "PF-STARTS-ON-END", "PF-COVERS", "PF-INSIDE");
    }

    private void save(String kopisId, LocalDate startDate, LocalDate endDate) {
        saved.add(performanceRepository.save(Performance.builder()
                .kopisId(kopisId)
                .name(kopisId)
                .startDate(startDate)
                .endDate(endDate)
                .theatre(theatre)
                .build()));
    }
}
