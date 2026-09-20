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

            if (condition.areas() != null && !condition.areas().isEmpty()) {
                predicates.add(root.get("area").in(condition.areas()));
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