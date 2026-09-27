package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceDetailItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisRelate;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.TicketingSite;
import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 테스트 전용 DB에서 실제 트랜잭션으로 writer를 검증한다.
 *
 * <p>테스트 메서드에 @Transactional을 붙이지 않는다. 테스트 트랜잭션 안에서 부르면 writer의 @Transactional이
 * 빠져도 지연 로딩이 성공해 버그를 가리기 때문이다. 결과는 별도 트랜잭션에서 다시 읽어 확인하고,
 * 만든 데이터는 테스트가 직접 지운다.
 */
@SpringBootTest
@ActiveProfiles({"local", "test"})
class KopisPerformanceWriterTest {

    private static final String KOPIS_ID = "PF-WRITER-TEST";

    @Autowired
    private KopisPerformanceWriter writer;

    @Autowired
    private PerformanceRepository performanceRepository;

    @Autowired
    private TheatreRepository theatreRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Theatre oldTheatre;
    private Theatre newTheatre;
    private Theatre longUrlTheatre;

    @BeforeEach
    void setUp() {
        oldTheatre = theatreRepository.save(Theatre.builder().kopisId("FC-WRITER-OLD").name("이전 극장").build());
        newTheatre = theatreRepository.save(Theatre.builder().kopisId("FC-WRITER-NEW").name("새 극장").build());
    }

    @AfterEach
    void tearDown() {
        performanceRepository.findByKopisId(KOPIS_ID).ifPresent(performanceRepository::delete);
        theatreRepository.deleteAll(List.of(oldTheatre, newTheatre));
        if (longUrlTheatre != null) {
            theatreRepository.delete(longUrlTheatre);
        }
    }

    @Test
    void 없는_공연은_insert한다() {
        // when
        KopisPerformanceWriter.Result result = writer.upsert(oldDetail(), oldTheatre);

        // then
        assertThat(result).isEqualTo(KopisPerformanceWriter.Result.INSERTED);
        Snapshot saved = load();
        assertThat(saved.name).isEqualTo("이전 이름");
        assertThat(saved.theatreId).isEqualTo(oldTheatre.getId());
        assertThat(saved.introImageUrls).containsExactly("old-1.jpg", "old-2.jpg");
        assertThat(saved.ticketingSiteNames).containsExactly("이전 예매처");
    }

    @Test
    void 기존_공연은_트랜잭션_밖에서_불러도_필드와_컬렉션을_새_값으로_update한다() {
        // given
        writer.upsert(oldDetail(), oldTheatre);
        Snapshot before = load();

        // when: 테스트 트랜잭션 없이 호출한다(지연 로딩 컬렉션 교체가 writer 트랜잭션 안에서 일어나야 성공).
        KopisPerformanceWriter.Result result = writer.upsert(newDetail("새 이름"), newTheatre);

        // then: 별도 트랜잭션에서 다시 읽은 값이 새 내용이다.
        assertThat(result).isEqualTo(KopisPerformanceWriter.Result.UPDATED);
        Snapshot after = load();
        assertThat(after.id).isEqualTo(before.id);
        assertThat(after.name).isEqualTo("새 이름");
        assertThat(after.theatreId).isEqualTo(newTheatre.getId());
        assertThat(after.kopisUpdatedAt).isEqualTo(LocalDateTime.of(2026, 9, 20, 18, 30));
        assertThat(after.introImageUrls).containsExactly("new-1.jpg");
        assertThat(after.ticketingSiteNames).containsExactly("예매처 A", "예매처 B");
        assertThat(after.createdAt).isEqualTo(before.createdAt);
        assertThat(after.updatedAt).isAfter(before.updatedAt);
    }

    @Test
    void update_도중_예외가_나면_필드와_컬렉션이_모두_이전_상태로_남는다() {
        // given
        writer.upsert(oldDetail(), oldTheatre);
        Snapshot before = load();

        // when: 예매처 이름이 컬럼 길이(255)를 넘어 커밋 시점의 flush에서 실패한다.
        // Hibernate는 공연 UPDATE와 컬렉션 DELETE를 먼저 실행하고 컬렉션 INSERT에서 실패하므로,
        // 이미 DB에 실행된 변경까지 롤백되는지 확인할 수 있다.
        KopisPerformanceDetailItem broken = detail("새 이름", "2026-09-20 18:30:00",
                List.of("new-1.jpg"), List.of("가".repeat(300)));
        assertThatThrownBy(() -> writer.upsert(broken, newTheatre))
                .isInstanceOf(RuntimeException.class);

        // then
        Snapshot after = load();
        assertThat(after).usingRecursiveComparison().isEqualTo(before);
    }

    @Test
    void 예매처와_소개_이미지가_같으면_update해도_그_행을_다시_쓰지_않는다() {
        // given
        writer.upsert(oldDetail(), oldTheatre);
        List<String> sitesBefore = rowLocations("performance_ticketing_sites");
        List<String> imagesBefore = rowLocations("performance_intro_images");

        // when: 이름만 바뀌고 예매처·소개 이미지는 같은 상세
        writer.upsert(detail("바뀐 이름", "2026-09-20 18:30:00", List.of("old-1.jpg", "old-2.jpg"), List.of("이전 예매처")),
                oldTheatre);

        // then: 공연은 갱신됐고, 컬렉션 행은 지웠다 다시 넣지 않았다(행 위치 ctid가 그대로).
        assertThat(load().name).isEqualTo("바뀐 이름");
        assertThat(sitesBefore).hasSize(1);
        assertThat(rowLocations("performance_ticketing_sites")).isEqualTo(sitesBefore);
        assertThat(rowLocations("performance_intro_images")).isEqualTo(imagesBefore);
    }

    @Test
    void 길이가_255자를_넘는_예매처_URL과_극장_웹사이트_URL도_저장한다() {
        // given: PF300163의 예매처 URL은 322자였다. 극장 웹사이트는 극장이 직접 입력해 길이를 예측할 수 없다.
        String longTicketUrl = "https://ticket.example/booking?" + "q".repeat(322 - 31);
        String longWebsiteUrl = "https://theatre.example/" + "w".repeat(300);
        longUrlTheatre = theatreRepository.save(Theatre.builder()
                .kopisId("FC-WRITER-LONG-URL").name("긴 주소 극장").websiteUrl(longWebsiteUrl).build());
        KopisPerformanceDetailItem detail = oldDetail();
        KopisRelate relate = new KopisRelate();
        ReflectionTestUtils.setField(relate, "name", "긴 주소 예매처");
        ReflectionTestUtils.setField(relate, "url", longTicketUrl);
        ReflectionTestUtils.setField(detail, "relates", List.of(relate));

        // when
        writer.upsert(detail, longUrlTheatre);

        // then
        assertThat(longTicketUrl).hasSize(322);
        assertThat(jdbcTemplate.queryForObject(
                "select url from performance_ticketing_sites"
                        + " where performance_id = (select id from performances where kopis_id = ?)",
                String.class, KOPIS_ID)).isEqualTo(longTicketUrl);
        assertThat(jdbcTemplate.queryForObject(
                "select website_url from theatres where kopis_id = 'FC-WRITER-LONG-URL'", String.class))
                .isEqualTo(longWebsiteUrl);
    }

    /** 공연의 컬렉션 행 위치(PostgreSQL ctid). 행을 지우고 다시 넣으면 바뀐다. */
    private List<String> rowLocations(String table) {
        return jdbcTemplate.queryForList(
                "select ctid::text from " + table
                        + " where performance_id = (select id from performances where kopis_id = ?) order by 1",
                String.class, KOPIS_ID);
    }

    /**
     * 트랜잭션 안에서 지연 로딩 컬렉션까지 읽어 트랜잭션 밖에서 비교할 수 있게 복사해 둔다.
     */
    private Snapshot load() {
        return transactionTemplate.execute(status -> {
            Performance performance = performanceRepository.findByKopisId(KOPIS_ID).orElseThrow();
            return new Snapshot(
                    performance.getId(),
                    performance.getName(),
                    performance.getTheatre().getId(),
                    performance.getKopisUpdatedAt(),
                    new ArrayList<>(performance.getIntroImageUrls()),
                    performance.getTicketingSites().stream().map(TicketingSite::getName).toList(),
                    performance.getCreatedAt(),
                    performance.getUpdatedAt());
        });
    }

    private record Snapshot(Long id, String name, Long theatreId, LocalDateTime kopisUpdatedAt,
            List<String> introImageUrls, List<String> ticketingSiteNames,
            LocalDateTime createdAt, LocalDateTime updatedAt) {
    }

    private static KopisPerformanceDetailItem oldDetail() {
        return detail("이전 이름", "2026-08-02 09:00:00", List.of("old-1.jpg", "old-2.jpg"), List.of("이전 예매처"));
    }

    private static KopisPerformanceDetailItem newDetail(String title) {
        return detail(title, "2026-09-20 18:30:00", List.of("new-1.jpg"), List.of("예매처 A", "예매처 B"));
    }

    private static KopisPerformanceDetailItem detail(String title, String updatedAt, List<String> introImageUrls,
            List<String> ticketingSiteNames) {
        KopisPerformanceDetailItem item = new KopisPerformanceDetailItem();
        ReflectionTestUtils.setField(item, "mt20id", KOPIS_ID);
        ReflectionTestUtils.setField(item, "title", title);
        ReflectionTestUtils.setField(item, "startDate", "2026.09.01");
        ReflectionTestUtils.setField(item, "endDate", "2026.12.31");
        ReflectionTestUtils.setField(item, "genre", "연극");
        ReflectionTestUtils.setField(item, "registeredAt", "2026-08-01 09:00:00");
        ReflectionTestUtils.setField(item, "updatedAt", updatedAt);
        ReflectionTestUtils.setField(item, "introImageUrls", new ArrayList<>(introImageUrls));
        ReflectionTestUtils.setField(item, "relates", ticketingSiteNames.stream().map(name -> {
            KopisRelate relate = new KopisRelate();
            ReflectionTestUtils.setField(relate, "name", name);
            ReflectionTestUtils.setField(relate, "url", "https://ticket.example/" + name);
            return relate;
        }).toList());
        return item;
    }
}
