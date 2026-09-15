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
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "performances")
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
    @CollectionTable(
            name = "performance_intro_images",
            joinColumns = @JoinColumn(name = "performance_id"))
    @OrderColumn(name = "sort_order")
    @Column(name = "image_url")
    private List<String> introImageUrls = new ArrayList<>();

    @ElementCollection
    @CollectionTable(
            name = "performance_ticketing_sites",
            joinColumns = @JoinColumn(name = "performance_id"))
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
}
