package com.polezhaiev.avtodiva.repository.spec.schedule;

import com.polezhaiev.avtodiva.model.ScheduleSlot;
import com.polezhaiev.avtodiva.model.Weekend;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

/**
 * Excludes slots that overlap a weekend of the same instructor on the same date.
 * Soft-deleted weekends are ignored: Hibernate applies the {@code @SQLRestriction} of {@link Weekend} to the subquery.
 */
public class WeekendConflictSpecification {
    @SuppressWarnings("ConstantConditions")
    public static Specification<ScheduleSlot> getSpecification() {
        return (root, query, criteriaBuilder) -> {
            Subquery<Long> subquery = query.subquery(Long.class);
            Root<Weekend> weekendRoot = subquery.from(Weekend.class);
            subquery.select(weekendRoot.get("id"));

            Predicate sameInstructor = criteriaBuilder.equal(weekendRoot.get("instructor"), root.get("instructor"));
            Predicate sameDate = criteriaBuilder.equal(weekendRoot.get("date"), root.get("date"));

            Predicate timeOverlap = criteriaBuilder.and(
                    criteriaBuilder.lessThan(weekendRoot.get("startTime"), root.get("endTime")),
                    criteriaBuilder.greaterThan(weekendRoot.get("endTime"), root.get("startTime"))
            );

            subquery.where(sameInstructor, sameDate, timeOverlap);

            return criteriaBuilder.not(criteriaBuilder.exists(subquery));
        };
    }
}
