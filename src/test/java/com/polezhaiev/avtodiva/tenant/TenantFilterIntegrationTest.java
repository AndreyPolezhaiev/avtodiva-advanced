package com.polezhaiev.avtodiva.tenant;

import com.polezhaiev.avtodiva.dto.schedule.SlotSearchParametersDto;
import com.polezhaiev.avtodiva.model.Car;
import com.polezhaiev.avtodiva.model.ScheduleSlot;
import com.polezhaiev.avtodiva.repository.CarRepository;
import com.polezhaiev.avtodiva.repository.InstructorRepository;
import com.polezhaiev.avtodiva.repository.ScheduleSlotRepository;
import com.polezhaiev.avtodiva.repository.ScheduleTemplateRepository;
import com.polezhaiev.avtodiva.repository.StudentRepository;
import com.polezhaiev.avtodiva.repository.WeekendRepository;
import com.polezhaiev.avtodiva.repository.spec.impl.ScheduleSlotSpecificationBuilder;
import com.polezhaiev.avtodiva.security.TenantContext;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Calls repositories directly with ids of another school. In the API most of these queries are preceded by a lookup
 * that already answers 404, so only this test shows that every query is filtered by itself.
 */
class TenantFilterIntegrationTest extends AbstractTenantIntegrationTest {

    private static final LocalTime LESSON_START = LocalTime.of(10, 0);
    private static final LocalTime LESSON_END = LocalTime.of(11, 0);

    @Autowired
    private CarRepository cars;
    @Autowired
    private InstructorRepository instructors;
    @Autowired
    private StudentRepository students;
    @Autowired
    private ScheduleSlotRepository slots;
    @Autowired
    private WeekendRepository weekends;
    @Autowired
    private ScheduleTemplateRepository templates;
    @Autowired
    private ScheduleSlotSpecificationBuilder slotSpecification;
    @Autowired
    private TransactionTemplate transaction;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private <T> T as(Long schoolId, Supplier<T> query) {
        TenantContext.setSchoolId(schoolId);
        try {
            return transaction.execute(status -> query.get());
        } finally {
            TenantContext.clear();
        }
    }

    private void run(Long schoolId, Runnable query) {
        as(schoolId, () -> {
            query.run();
            return true;
        });
    }

    private void assertCrudIsFiltered(JpaRepository<?, Long> repository, long ownId, long foreignId) {
        assertThat(as(a.id(), () -> repository.findById(ownId).isPresent())).isTrue();
        assertThat(as(a.id(), () -> repository.findById(foreignId).isPresent())).isFalse();
        assertThat(as(a.id(), () -> repository.existsById(foreignId))).isFalse();
        assertThat(as(a.id(), () -> repository.findAllById(List.of(ownId, foreignId)).size())).isEqualTo(1);
        // without a school nothing is visible
        assertThat(as(null, () -> repository.findAll().size())).isZero();
        assertThat(as(null, () -> repository.findById(ownId).isPresent())).isFalse();
        assertThat(as(null, () -> repository.count())).isZero();
    }

    @Test
    void crudMethods_areFiltered() {
        assertCrudIsFiltered(cars, a.car(), b.car());
        assertCrudIsFiltered(instructors, a.instructor(), b.instructor());
        assertCrudIsFiltered(students, a.student(), b.student());
        assertCrudIsFiltered(slots, a.lesson(), b.lesson());
        assertCrudIsFiltered(weekends, a.weekend(), b.weekend());
        assertCrudIsFiltered(templates, a.template(), b.template());
    }

    @Test
    void derivedQueries_areFiltered() {
        assertThat(as(a.id(), () -> cars.existsByNameIgnoreCase("car a"))).isTrue();
        assertThat(as(a.id(), () -> cars.existsByNameIgnoreCase("car b"))).isFalse();
        assertThat(as(a.id(), () -> cars.findByName("Car B"))).isEmpty();
        assertThat(as(a.id(), () -> instructors.existsByNameIgnoreCase("instructor b"))).isFalse();
        assertThat(as(a.id(), () -> students.existsByPhoneNumber("380500000002"))).isFalse();
        assertThat(as(a.id(), () -> students.findByPhoneNumber("380500000002"))).isEmpty();
        assertThat(as(a.id(), () -> slots.findSlotById(b.lesson()))).isEmpty();
    }

    /** Every query is also run for school B itself to make sure that its arguments do match B's data. */
    @Test
    void selectQueries_areFiltered() {
        List<Supplier<Boolean>> findsDataOfB = List.of(
                () -> slots.existsBookedInstructorAndCarConflict(
                        b.instructor(), b.car(), DATE, LESSON_START, LESSON_END),
                () -> slots.existsBookedInstructorAndCarConflictExcluding(
                        b.instructor(), b.car(), DATE, LESSON_START, LESSON_END, null),
                () -> slots.existsBookedStudentConflict(b.student(), DATE, LESSON_START, LESSON_END, null),
                () -> !slots.findBookedInstructorSlots(b.instructor(), DATE, LESSON_START, LESSON_END).isEmpty(),
                () -> slots.findLastBookedStudentSlot(b.student()).isPresent(),
                () -> !slots.findAllMaxDatesGrouped(List.of(b.instructor()), List.of(b.car())).isEmpty(),
                () -> !slots.findFilteredByDateBetween(
                        DATE, DATE, List.of(b.instructor()), List.of(b.car())).isEmpty(),
                () -> weekends.existsWeekendConflict(
                        b.instructor(), DATE, LocalTime.of(15, 0), LocalTime.of(16, 0)),
                () -> weekends.findByIdWithInstructor(b.weekend()).isPresent(),
                () -> !instructors.findAllWithIntervalsById(List.of(b.instructor())).isEmpty(),
                () -> instructors.findAllWithIntervals().stream().anyMatch(i -> i.getId().equals(b.instructor())));

        for (int i = 0; i < findsDataOfB.size(); i++) {
            assertThat(as(b.id(), findsDataOfB.get(i))).as("query %d in school B", i).isTrue();
            assertThat(as(a.id(), findsDataOfB.get(i))).as("query %d in school A", i).isFalse();
        }
    }

    @Test
    void bulkUpdates_areFiltered() {
        List<Runnable> updatesOfB = List.of(
                () -> slots.releaseAllSlotsByStudentId(b.student()),
                () -> slots.softDeleteOverlappingFreeSlots(
                        b.instructor(), b.car(), DATE, LocalTime.of(12, 0), LocalTime.of(13, 0), null),
                () -> slots.softDeleteAllByCarId(b.car()),
                () -> slots.softDeleteAllByInstructorId(b.instructor()));

        for (int i = 0; i < updatesOfB.size(); i++) {
            var before = snapshot(b);
            run(a.id(), updatesOfB.get(i));
            assertThat(snapshot(b)).as("update %d in school A", i).isEqualTo(before);

            run(b.id(), updatesOfB.get(i));
            assertThat(snapshot(b)).as("update %d in school B", i).isNotEqualTo(before);
            jdbcTemplate.update("UPDATE schedule_slots SET is_deleted = false WHERE school_id = ?", b.id());
        }
    }

    /**
     * Ids of instructors and cars differ between schools, so the subqueries can match a row of another school only if
     * the data is inconsistent. It is made so here on purpose, to check the filter of the subqueries themselves.
     */
    @Test
    void specificationSubqueries_areFiltered() {
        SlotSearchParametersDto free = new SlotSearchParametersDto();
        free.setBooked(false);
        Supplier<List<Long>> search = () -> slots.findAll(slotSpecification.build(free)).stream()
                .map(ScheduleSlot::getId).toList();

        jdbcTemplate.update("""
                INSERT INTO schedule_slots (id, date, start_time, end_time, instructor_id, car_id, booked, school_id)
                VALUES (5000001, ?, '12:00', '13:00', ?, ?, true, ?)
                """, DATE, a.instructor(), a.car(), b.id());
        jdbcTemplate.update("""
                INSERT INTO weekends (id, date, start_time, end_time, instructor_id, school_id)
                VALUES (5000002, ?, '12:00', '13:00', ?, ?)
                """, DATE, a.instructor(), b.id());
        assertThat(as(a.id(), search)).containsExactly(a.freeSlot());

        jdbcTemplate.update("UPDATE schedule_slots SET school_id = ? WHERE id = 5000001", a.id());
        assertThat(as(a.id(), search)).isEmpty();
        jdbcTemplate.update("DELETE FROM schedule_slots WHERE id = 5000001");
        jdbcTemplate.update("UPDATE weekends SET school_id = ? WHERE id = 5000002", a.id());
        assertThat(as(a.id(), search)).isEmpty();
    }

    @Test
    void insertWithoutSchool_fails() {
        Car car = new Car();
        car.setName("Nobody's");
        car.setLessonPrice(BigDecimal.ONE);

        assertThatThrownBy(() -> run(null, () -> cars.save(car)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
