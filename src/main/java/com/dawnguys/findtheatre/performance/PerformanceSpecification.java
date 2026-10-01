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
            } else {
                // state를 명시적으로 지정하지 않으면 이미 종료된 공연은 기본적으로 제외한다(팀 정책, 2026-10-01).
                // 종료된 공연을 보고 싶으면 state=ENDED로 명시적으로 요청해야 한다.
                predicates.add(cb.not(endedPredicate(root, cb)));
            }

            if (condition.startDate() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("endDate"), condition.startDate()));
            }

            if (condition.endDate() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("startDate"), condition.endDate()));
            }

            // 동점(종료여부, 시작일 모두 같음)인 공연들의 순서를 id로 고정해, 페이지네이션 중
            // 항목이 중복되거나 빠지는 일을 막는다. Pageable에 명시적으로 sort가 지정되면
            // Spring Data가 이 orderBy를 덮어쓰므로, 정렬 파라미터를 따로 안 받는
            // 현재 API 설계와 맞물려서만 유효하다.
            query.orderBy(cb.asc(endedRank(root, cb)), cb.asc(root.get("startDate")), cb.asc(root.get("id")));

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    /**
     * 종료 여부를 정렬용 0/1 값으로 변환한다(0=안 끝남, 1=끝남).
     * ⚠️ 이 판단 기준은 PerformanceStatus.isEnded() 및
     * PerformanceRepository.findAllExcludingEnded와 반드시 같은 기준을 유지해야 한다.
     * 종료 기준이 바뀌면 세 곳 모두 함께 수정할 것.
     */
    private static Expression<Integer> endedRank(Root<Performance> root, CriteriaBuilder cb) {
        Predicate ended = endedPredicate(root, cb);
        return cb.<Integer>selectCase().when(ended, 1).otherwise(0);
    }

    /**
     * 공연이 종료되었는지 여부를 나타내는 조건식. state 파라미터로 ENDED/ONGOING을 명시 요청할 때도
     * (statusPredicate) 반드시 이 메서드를 통해서만 종료 여부를 판단한다 — 별도로 endDate만 보는
     * 코드를 statusPredicate 안에 중복으로 두면, openRun 처리 기준이 서로 벌어지는 사고가 난다
     * (2026-10-01에 실제로 이렇게 벌어져 있던 걸 발견해서 통합함).
     *
     * openRun(오픈런) 공연은 endDate가 과거로 찍혀 있어도 종료로 보지 않는다
     * (KOPIS 데이터 특성상 오픈런인데 종료일이 들어와 있는 경우가 다수 있음, 2026-10-01 확인).
     * ⚠️ 이 판단 기준은 PerformanceStatus.isEnded() 및
     * PerformanceRepository.findAllExcludingEnded와 반드시 같은 기준을 유지해야 한다.
     */
    private static Predicate endedPredicate(Root<Performance> root, CriteriaBuilder cb) {
        LocalDate today = PerformanceStatus.today();
        Path<Boolean> openRun = root.get("openRun");
        Path<LocalDate> endDate = root.get("endDate");
        Predicate isOpenRun = cb.and(cb.isNotNull(openRun), cb.isTrue(openRun));
        Predicate endedByDate = cb.and(cb.isNotNull(endDate), cb.lessThan(endDate, today));
        return cb.and(cb.not(isOpenRun), endedByDate);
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

        Predicate started = cb.or(cb.isNull(startDate), cb.lessThanOrEqualTo(startDate, today));
        Predicate notStarted = cb.and(cb.isNotNull(startDate), cb.greaterThan(startDate, today));
        Predicate ended = endedPredicate(root, cb);

        return switch (status) {
            case UPCOMING -> notStarted;
            case ENDED -> cb.and(started, ended);
            case ONGOING -> cb.and(started, cb.not(ended));
        };
    }
}