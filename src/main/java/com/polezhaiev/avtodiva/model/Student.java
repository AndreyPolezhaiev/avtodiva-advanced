package com.polezhaiev.avtodiva.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.Data;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.TenantId;

import java.util.List;

@Entity
@Table(name = "students")
@Data
@SQLDelete(sql = "UPDATE students SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class Student {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Size(min = 10)
    @Column(name = "phone_number", nullable = false)
    private String phoneNumber;

    @ToString.Exclude
    @OneToMany(mappedBy = "student", fetch = FetchType.LAZY)
    private List<ScheduleSlot> scheduleSlots;

    /** Set by Hibernate from the current tenant, see TenantIdentifierResolver. */
    @TenantId
    @Setter(AccessLevel.NONE)
    @Column(name = "school_id", nullable = false, updatable = false)
    private Long schoolId;

    @Column(name = "is_deleted", nullable = false)
    private boolean isDeleted = false;
}
