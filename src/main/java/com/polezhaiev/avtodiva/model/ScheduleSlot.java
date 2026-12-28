package com.polezhaiev.avtodiva.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Data;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

@Entity
@Table(name = "schedule_slots")
@Data
@SQLDelete(sql = "UPDATE schedule_slots SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class ScheduleSlot {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "schedule_slot_seq_gen")
    @SequenceGenerator(
            name = "schedule_slot_seq_gen",
            sequenceName = "schedule_slot_id_sequence",
            allocationSize = 50
    )
    private Long id;

    @Column(nullable = false)
    private LocalDate date;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @ToString.Exclude
    @ManyToOne
    private Instructor instructor;

    @ToString.Exclude
    @ManyToOne
    private Car car;

    @ToString.Exclude
    @ManyToOne
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private Student student;
    private String description;
    private String link;
    private Boolean booked;

    /** Car's lesson price fixed when the slot was booked; null for a free slot. */
    @Column(name = "lesson_price", precision = 10, scale = 2)
    private BigDecimal lessonPrice;

    /** Set by Hibernate from the current tenant, see TenantIdentifierResolver. */
    @TenantId
    @Setter(AccessLevel.NONE)
    @Column(name = "school_id", nullable = false, updatable = false)
    private Long schoolId;

    @Column(name = "is_deleted", nullable = false)
    private boolean isDeleted = false;
}
