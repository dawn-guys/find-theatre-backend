package com.dawnguys.findtheatre.performance;

import com.dawnguys.findtheatre.common.BaseEntity;
import com.dawnguys.findtheatre.theatre.Theatre;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
// 공연 기간으로 거르는 조회(검색 필터, KOPIS 재검증)가 전체 스캔으로 떨어지지 않게 한다.
// 검색 인덱스에는 검색 조건과 정렬에 쓰는 컬럼을 모두 담아, 줄거리 등이 든 테이블을 읽지 않고 id를 찾게 한다.
@Table(name = "performances",
        indexes = {
                @Index(name = "idx_performances_start_end_date", columnList = "start_date, end_date"),
                @Index(name = "idx_performances_search", columnList = "start_date, id, end_date, name, genre, theatre_id")
        })
public class Performance extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    private String ageLimit;

    private String runtime;

    @Column(columnDefinition = "TEXT")
    private String synopsis;

    private String genre;

    private Boolean forChildren;

    @Column(name = "kopis_id", nullable = false, unique = true)
    private String kopisId;

    private LocalDate startDate;

    private LocalDate endDate;

    private String posterUrl;

    private String area;

    private Boolean openRun;

    private String state;

    @Column(name = "cast_members", columnDefinition = "TEXT") // "cast"는 PostgreSQL 예약어라 컬럼명으로 쓸 수 없다.
    private String cast;

    @Column(columnDefinition = "TEXT")
    private String ticketPrice;

    private Boolean visit;

    private Boolean daehakro;

    private Boolean festival;

    private Boolean musical;

    private LocalDateTime kopisRegisteredAt;

    private LocalDateTime kopisUpdatedAt;

    @Column(columnDefinition = "TEXT")
    private String showTimeGuidance;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "theatre_id", nullable = false)
    private Theatre theatre;

    @ElementCollection
    @CollectionTable(name = "performance_intro_images", joinColumns = @JoinColumn(name = "performance_id"))
    @OrderColumn(name = "sort_order")
    @Column(name = "image_url")
    @BatchSize(size = 20)
    private List<String> introImageUrls = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "performance_ticketing_sites", joinColumns = @JoinColumn(name = "performance_id"))
    private List<TicketingSite> ticketingSites = new ArrayList<>();

    @Builder
    public Performance(String kopisId, String name, String ageLimit, String runtime, String synopsis, String genre,
            Boolean forChildren, LocalDate startDate, LocalDate endDate, String posterUrl, String area,
            Boolean openRun, String state, String cast, String ticketPrice,
            Boolean visit, Boolean daehakro, Boolean festival, Boolean musical,
            LocalDateTime kopisRegisteredAt, LocalDateTime kopisUpdatedAt, String showTimeGuidance, Theatre theatre,
            List<String> introImageUrls, List<TicketingSite> ticketingSites) {
        this.kopisId = kopisId;
        this.name = name;
        this.ageLimit = ageLimit;
        this.runtime = runtime;
        this.synopsis = synopsis;
        this.genre = genre;
        this.forChildren = forChildren;
        this.startDate = startDate;
        this.endDate = endDate;
        this.posterUrl = posterUrl;
        this.area = area;
        this.openRun = openRun;
        this.state = state;
        this.cast = cast;
        this.ticketPrice = ticketPrice;
        this.visit = visit;
        this.daehakro = daehakro;
        this.festival = festival;
        this.musical = musical;
        this.kopisRegisteredAt = kopisRegisteredAt;
        this.kopisUpdatedAt = kopisUpdatedAt;
        this.showTimeGuidance = showTimeGuidance;
        this.theatre = theatre;
        this.introImageUrls = introImageUrls != null ? introImageUrls : new ArrayList<>();
        this.ticketingSites = ticketingSites != null ? ticketingSites : new ArrayList<>();
    }

    /**
     * KOPIS 상세 응답으로 새로 만든 공연(source)의 값으로 이 공연을 갱신한다.
     * id, kopisId, 로컬 감사 필드(createdAt/updatedAt)는 그대로 둔다.
     * 컬렉션은 Hibernate가 관리하는 인스턴스를 유지해야 하므로 새 리스트로 바꾸지 않고 내용만 교체한다.
     * 내용이 같으면 교체하지 않는다. 특히 예매처는 순서 컬럼이 없는 bag이라, 교체하면 Hibernate가 행을 모두 지우고
     * 다시 넣기 때문이다(매일 동기화에서 수천 행의 불필요한 쓰기).
     */
    public void updateFrom(Performance source) {
        this.name = source.name;
        this.ageLimit = source.ageLimit;
        this.runtime = source.runtime;
        this.synopsis = source.synopsis;
        this.genre = source.genre;
        this.forChildren = source.forChildren;
        this.startDate = source.startDate;
        this.endDate = source.endDate;
        this.posterUrl = source.posterUrl;
        this.area = source.area;
        this.openRun = source.openRun;
        this.state = source.state;
        this.cast = source.cast;
        this.ticketPrice = source.ticketPrice;
        this.visit = source.visit;
        this.daehakro = source.daehakro;
        this.festival = source.festival;
        this.musical = source.musical;
        this.kopisRegisteredAt = source.kopisRegisteredAt;
        this.kopisUpdatedAt = source.kopisUpdatedAt;
        this.showTimeGuidance = source.showTimeGuidance;
        this.theatre = source.theatre;
        if (!new ArrayList<>(this.introImageUrls).equals(source.introImageUrls)) {
            this.introImageUrls.clear();
            this.introImageUrls.addAll(source.introImageUrls);
        }
        // bag은 DB에서 읽는 순서가 보장되지 않으므로 순서와 무관하게 비교한다.
        if (!sameElements(this.ticketingSites, source.ticketingSites)) {
            this.ticketingSites.clear();
            this.ticketingSites.addAll(source.ticketingSites);
        }
    }

    /** openRun이 null이면 open-run이 아닌 것으로 취급한다. */
    public boolean isOpenRun() {
        return Boolean.TRUE.equals(this.openRun);
    }

    /** 순서와 무관하게, 같은 값의 개수까지 같으면 true. (Hibernate bag의 equals는 인스턴스 비교라 쓸 수 없다.) */
    private static <T> boolean sameElements(Collection<T> a, Collection<T> b) {
        return a.size() == b.size() && countByValue(a).equals(countByValue(b));
    }

    private static <T> Map<T, Long> countByValue(Collection<T> values) {
        return values.stream().collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    }
}