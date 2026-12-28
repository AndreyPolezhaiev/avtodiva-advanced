package com.polezhaiev.avtodiva.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Data;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.TenantId;

import java.math.BigDecimal;
import java.util.List;

@Entity
@Table(name = "cars")
@Data
@SQLDelete(sql = "UPDATE cars SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class Car {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "lesson_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal lessonPrice;

    @ToString.Exclude
    @OneToMany(
            mappedBy = "car",
            fetch = FetchType.LAZY
    )
    private List<ScheduleSlot> slots;

    /** Set by Hibernate from the current tenant, see TenantIdentifierResolver. */
    @TenantId
    @Setter(AccessLevel.NONE)
    @Column(name = "school_id", nullable = false, updatable = false)
    private Long schoolId;

    @Column(name = "is_deleted", nullable = false)
    private boolean isDeleted = false;
}
