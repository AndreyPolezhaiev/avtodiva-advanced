package com.polezhaiev.avtodiva.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.TenantId;

import java.time.LocalDate;
import java.time.LocalTime;

@Entity
@Table(name = "weekends")
@Getter @Setter
@ToString(onlyExplicitlyIncluded = true)
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@SQLDelete(sql = "UPDATE weekends SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class Weekend {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "weekend_seq_gen")
    @SequenceGenerator(
            name = "weekend_seq_gen",
            sequenceName = "weekend_id_seq",
            allocationSize = 20
    )
    @EqualsAndHashCode.Include
    @ToString.Include
    private Long id;

    @ToString.Include
    @Column(nullable = false)
    private LocalDate date;

    @ToString.Include
    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @ToString.Include
    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "instructor_id", nullable = false)
    @ToString.Exclude
    private Instructor instructor;

    /** Set by Hibernate from the current tenant, see TenantIdentifierResolver. */
    @TenantId
    @Setter(AccessLevel.NONE)
    @Column(name = "school_id", nullable = false, updatable = false)
    private Long schoolId;

    @Column(name = "is_deleted", nullable = false)
    private boolean isDeleted = false;
}
