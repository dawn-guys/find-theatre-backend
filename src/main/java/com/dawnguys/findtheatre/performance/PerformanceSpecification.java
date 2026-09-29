package com.dawnguys.findtheatre.performance;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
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
                String escapedKeyword = escapeLikePattern(normalizedKeyword);
                predicates.add(cb.like(
                        cb.function("REPLACE", String.class, root.get("name"), cb.literal(" "), cb.literal("")),
                        "%" + escapedKeyword + "%",
                        '\\'));
            }

            if (condition.genres() != null && !condition.genres().isEmpty()) {
                predicates.add(root.get("genre").in(condition.genres()));
            }

            if (condition.areas() != null && !condition.areas().isEmpty()) {
                predicates.add(root.get("theatre").get("sido").in(condition.areas()));
            }

            if (condition.districts() != null && !condition.districts().isEmpty()) {
                predicates.add(root.get("theatre").get("gugun").in(condition.districts()));
            }

            if (condition.state() != null && !condition.state().isBlank()) {
                predicates.add(statusPredicate(root, cb, parseStatus(condition.state())));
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

    // 키워드에 포함된 LIKE 와일드카드(%, _, \)를 이스케이프해 의도치 않은 매칭을 방지한다.
    // (TheatreService.escapeLikePattern과 동일한 로직 - 추후 공용 유틸로 추출 고려)
    private static String escapeLikePattern(String keyword) {
        return keyword
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    private static PerformanceStatus parseStatus(String state) {
        try {
            return PerformanceStatus.valueOf(state.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_PERFORMANCE_STATE);
        }
    }

    private static Predicate statusPredicate(Root<Performance> root, CriteriaBuilder cb, PerformanceStatus status) {
        LocalDate today = PerformanceStatus.today();
        Path<LocalDate> startDate = root.get("startDate");
        Path<LocalDate> endDate = root.get("endDate");

        // startDate가 null이면 이미 시작한 것으로 취급한다 (PerformanceStatus.of와 동일한 기준).
        Predicate started = cb.or(cb.isNull(startDate), cb.lessThanOrEqualTo(startDate, today));
        Predicate notStarted = cb.and(cb.isNotNull(startDate), cb.greaterThan(startDate, today));
        // endDate가 null이면 아직 끝나지 않은 것으로 취급한다. openRun 여부는 보지 않는다 -
        // openRun=true여도 endDate가 지난 공연은 실제로 종료된 경우가 있음을 확인함
        // (PerformanceStatus.isEnded와 동일 기준).
        Predicate endedByDate = cb.and(cb.isNotNull(endDate), cb.lessThan(endDate, today));

        return switch (status) {
            case UPCOMING -> notStarted;
            case ENDED -> cb.and(started, endedByDate);
            case ONGOING -> cb.and(started, cb.not(endedByDate));
        };
    }
}