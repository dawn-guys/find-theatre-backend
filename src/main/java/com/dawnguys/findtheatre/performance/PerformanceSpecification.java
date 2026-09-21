package com.dawnguys.findtheatre.performance;

import com.dawnguys.findtheatre.performance.dto.PerformanceSearchCondition;
import jakarta.persistence.criteria.Predicate;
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

            if (condition.state() != null && !condition.state().isBlank()) {
                predicates.add(cb.equal(root.get("state"), condition.state()));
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
}