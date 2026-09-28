package com.dawnguys.findtheatre.performance;

import com.dawnguys.findtheatre.performance.dto.PerformanceSearchCondition;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

public class PerformanceSpecification {

    public static Specification<Performance> from(PerformanceSearchCondition condition) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (condition.keyword() != null && !condition.keyword().isBlank()) {
                String normalizedKeyword = condition.keyword().replaceAll("\\s+", "");
                predicates.add(cb.like(
                        cb.function("REPLACE", String.class, root.get("name"), cb.literal(" "), cb.literal("")),
                        "%" + normalizedKeyword + "%"));
            }

            if (condition.genres() != null && !condition.genres().isEmpty()) {
                predicates.add(root.get("genre").in(condition.genres()));
            }

            // area/district는 Performance 자체 필드가 아니라 연관된 Theatre의 sido/gugun을 기준으로 검색한다.
            // 두 조건이 같은 소스(Theatre)에서 나와야 "시/도 선택 -> 그 안의 구만 필터링" 같은 계층 관계가 항상 일치한다.
            if (condition.areas() != null && !condition.areas().isEmpty()) {
                predicates.add(root.get("theatre").get("sido").in(condition.areas()));
            }

            if (condition.districts() != null && !condition.districts().isEmpty()) {
                predicates.add(root.get("theatre").get("gugun").in(condition.districts()));
            }

            // performances.state는 KOPIS 적재 시점 값이라 시간이 지나면 실제 상태와 어긋난다(PerformanceStatus
            // 참고).
            // 그래서 DB 컬럼과 비교하지 않고, "오늘 날짜 vs 공연 기간"을 쿼리 조건으로 직접 계산한다.
            if (condition.state() != null && !condition.state().isBlank()) {
                predicates.add(statusPredicate(root, cb, PerformanceStatus.valueOf(condition.state().toUpperCase())));
            }

            if (condition.startDate() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("endDate"), condition.startDate()));
            }

            if (condition.endDate() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("startDate"), condition.endDate()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static Predicate statusPredicate(Root<Performance> root, CriteriaBuilder cb, PerformanceStatus status) {
        LocalDate today = PerformanceStatus.today();
        Path<LocalDate> startDate = root.get("startDate");
        Path<LocalDate> endDate = root.get("endDate");

        Predicate started = cb.lessThanOrEqualTo(startDate, today);
        Predicate notStarted = cb.greaterThan(startDate, today);
        Predicate isOpenRun = cb.isTrue(cb.coalesce(root.get("openRun"), false));
        Predicate endedByDate = cb.and(cb.not(isOpenRun), cb.lessThan(endDate, today));

        return switch (status) {
            case UPCOMING -> notStarted;
            case ENDED -> cb.and(started, endedByDate);
            case ONGOING -> cb.and(started, cb.not(endedByDate));
        };
    }
}