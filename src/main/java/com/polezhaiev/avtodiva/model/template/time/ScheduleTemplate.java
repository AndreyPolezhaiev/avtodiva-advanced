package com.polezhaiev.avtodiva.model.template.time;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.TenantId;

import java.util.List;

@Entity
@Table(name = "schedule_template")
@Getter
@Setter
@ToString(onlyExplicitlyIncluded = true)
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@SQLDelete(sql = "UPDATE schedule_template SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class ScheduleTemplate {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "schedule_template_seq_gen")
    @SequenceGenerator(
            name = "schedule_template_seq_gen",
            sequenceName = "schedule_template_id_seq",
            allocationSize = 20
    )
    @EqualsAndHashCode.Include
    @ToString.Include
    private Long id;

    @ElementCollection
    @CollectionTable(
            name = "template_time_slots",
            joinColumns = @JoinColumn(name = "template_id"))
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private List<TimeSlot> intervals;

    /** Set by Hibernate from the current tenant, see TenantIdentifierResolver. */
    @TenantId
    @Setter(AccessLevel.NONE)
    @Column(name = "school_id", nullable = false, updatable = false)
    private Long schoolId;

    @Column(name = "is_deleted", nullable = false)
    private boolean isDeleted = false;
}
