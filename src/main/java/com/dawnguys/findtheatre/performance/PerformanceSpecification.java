package com.dawnguys.findtheatre.performance;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.performance.dto.PerformanceSearchCondition;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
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

            // 상태(state) 파라미터를 따로 안 줘도, 목록 화면에서 이미 종료된 공연이 맨 앞에
            // 나오지 않도록 기본 정렬을 넣는다. Pageable에 명시적으로 sort가 지정되면
            // Spring Data가 이 orderBy를 덮어쓰므로, 정렬 파라미터를 따로 안 받는
            // 현재 API 설계와 맞물려서만 유효하다.
            query.orderBy(cb.asc(endedRank(root, cb)), cb.asc(root.get("startDate")), cb.asc(root.get("id")));

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    /**
     * 종료 여부를 정렬용 0/1 값으로 변환한다(0=안 끝남, 1=끝남).
     * ⚠️ 이 판단 기준(endDate < today)은 PerformanceStatus.isEnded()와 반드시 같은 기준을
     * 유지해야 한다. 종료 기준이 바뀌면 두 곳(및 PerformanceRepository.findAllOrderByStatus)
     * 모두 함께 수정할 것.
     */
    private static Expression<Integer> endedRank(Root<Performance> root, CriteriaBuilder cb) {
        LocalDate today = PerformanceStatus.today();
        Path<LocalDate> endDate = root.get("endDate");
        Predicate ended = cb.and(cb.isNotNull(endDate), cb.lessThan(endDate, today));
        return cb.<Integer>selectCase().when(ended, 1).otherwise(0);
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

        Predicate started = cb.or(cb.isNull(startDate), cb.lessThanOrEqualTo(startDate, today));
        Predicate notStarted = cb.and(cb.isNotNull(startDate), cb.greaterThan(startDate, today));
        Predicate endedByDate = cb.and(cb.isNotNull(endDate), cb.lessThan(endDate, today));

        return switch (status) {
            case UPCOMING -> notStarted;
            case ENDED -> cb.and(started, endedByDate);
            case ONGOING -> cb.and(started, cb.not(endedByDate));
        };
    }
}