package com.polezhaiev.avtodiva.weekend;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WeekendIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDate DATE = LocalDate.now().plusDays(7);

    private String token;
    private long instructorA;
    private long instructorB;
    private long carX;
    private long carY;
    private long student1;
    private long student2;

    @BeforeEach
    void setUp() throws Exception {
        token = adminToken();
        instructorA = createInstructor(token, "Instructor A");
        instructorB = createInstructor(token, "Instructor B");
        carX = createCar(token, "Car X");
        carY = createCar(token, "Car Y");
        student1 = createStudent(token, "Student One", "380500000001");
        student2 = createStudent(token, "Student Two", "380500000002");
    }

    private Map<String, Object> weekend(long instructorId, LocalDate date, String start, String end) {
        return Map.of(
                "date", date.toString(),
                "startTime", start,
                "endTime", end,
                "instructorId", instructorId);
    }

    @SafeVarargs
    private ResultActions createWeekends(Map<String, Object>... weekends) throws Exception {
        return mockMvc.perform(post("/api/weekends")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(List.of(weekends))));
    }

    private long createWeekendId(Map<String, Object> weekend) throws Exception {
        return readJson(createWeekends(weekend).andExpect(status().isCreated()).andReturn())
                .get(0).get("id").asLong();
    }

    private ResultActions updateWeekend(long id, Map<String, Object> weekend) throws Exception {
        return mockMvc.perform(put("/api/weekends/{id}", id)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(weekend)));
    }

    private long bookLesson(long instructorId, long carId, long studentId, String start, String end) throws Exception {
        Map<String, Object> body = new HashMap<>(weekend(instructorId, DATE, start, end));
        body.put("carId", carId);
        body.put("studentId", studentId);
        return readJson(mockMvc.perform(post("/api/schedule")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated())
                .andReturn()).get("id").asLong();
    }

    private List<Long> searchSlotIds(boolean booked) throws Exception {
        JsonNode found = readJson(mockMvc.perform(get("/api/schedule/search")
                        .header("Authorization", bearer(token))
                        .param("booked", String.valueOf(booked)))
                .andExpect(status().isOk())
                .andReturn());
        List<Long> ids = new ArrayList<>();
        found.forEach(slot -> ids.add(slot.get("id").asLong()));
        return ids;
    }

    private int activeRows(String table) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE is_deleted = false", Integer.class);
    }

    // ---- free slots are hidden by weekends ----

    @Test
    void freeSlotsInsideWeekend_stayInDbButAreHidden_andReturnAfterWeekendIsDeleted() throws Exception {
        long first = insertFreeSlot(instructorA, carX, DATE, "09:00", "10:00");
        long second = insertFreeSlot(instructorA, carX, DATE, "10:00", "11:00");
        assertThat(searchSlotIds(false)).containsExactly(first, second);

        long weekendId = createWeekendId(weekend(instructorA, DATE, "00:00", "23:59"));

        assertThat(searchSlotIds(false)).isEmpty();
        assertThat(activeRows("schedule_slots")).isEqualTo(2);

        mockMvc.perform(delete("/api/weekends/{id}", weekendId).header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT is_deleted FROM weekends WHERE id = ?", Boolean.class, weekendId)).isTrue();
        assertThat(searchSlotIds(false)).containsExactly(first, second);
    }

    @Test
    void partialWeekend_hidesOnlyOverlappingSlotsOfThatInstructorAndDate() throws Exception {
        long endsWhenWeekendStarts = insertFreeSlot(instructorA, carX, DATE, "09:00", "10:00");
        long overlapsStart = insertFreeSlot(instructorA, carX, DATE, "09:30", "10:30");
        long inside = insertFreeSlot(instructorA, carX, DATE, "10:30", "11:30");
        long overlapsEnd = insertFreeSlot(instructorA, carX, DATE, "11:30", "12:30");
        long startsWhenWeekendEnds = insertFreeSlot(instructorA, carX, DATE, "12:00", "13:00");
        long otherInstructor = insertFreeSlot(instructorB, carY, DATE, "10:30", "11:30");
        long otherDate = insertFreeSlot(instructorA, carX, DATE.plusDays(1), "10:30", "11:30");

        createWeekendId(weekend(instructorA, DATE, "10:00", "12:00"));

        assertThat(searchSlotIds(false))
                .containsExactlyInAnyOrder(endsWhenWeekendStarts, startsWhenWeekendEnds, otherInstructor, otherDate)
                .doesNotContain(overlapsStart, inside, overlapsEnd);
    }

    // ---- weekends can't be placed over booked lessons ----

    @Test
    void create_overBookedLessons_returns409WithLessonsAndSavesNothing() throws Exception {
        long lesson1 = bookLesson(instructorA, carX, student1, "10:00", "11:00");
        long lesson2 = bookLesson(instructorA, carY, student2, "12:00", "13:00");
        bookLesson(instructorA, carX, student1, "15:00", "16:00"); // outside the weekend
        bookLesson(instructorB, carY, student2, "10:00", "11:00"); // another instructor

        String displayDate = DATE.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"));

        createWeekends(
                weekend(instructorA, DATE.plusDays(1), "00:00", "23:59"), // valid itself, but must not be saved
                weekend(instructorA, DATE, "09:00", "13:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.path").value("/api/weekends"))
                .andExpect(jsonPath("$.message").value("There are booked lessons at this time: "
                        + displayDate + " 10:00–11:00 — Instructor: Instructor A, Student: Student One, Car: Car X; "
                        + displayDate + " 12:00–13:00 — Instructor: Instructor A, Student: Student Two, Car: Car Y"))
                .andExpect(jsonPath("$.conflictingLessons", hasSize(2)))
                .andExpect(jsonPath("$.conflictingLessons[0].slotId").value(lesson1))
                .andExpect(jsonPath("$.conflictingLessons[0].date").value(DATE.toString()))
                .andExpect(jsonPath("$.conflictingLessons[0].startTime", startsWith("10:00")))
                .andExpect(jsonPath("$.conflictingLessons[0].endTime", startsWith("11:00")))
                .andExpect(jsonPath("$.conflictingLessons[0].instructorName").value("Instructor A"))
                .andExpect(jsonPath("$.conflictingLessons[0].studentName").value("Student One"))
                .andExpect(jsonPath("$.conflictingLessons[0].carName").value("Car X"))
                .andExpect(jsonPath("$.conflictingLessons[1].slotId").value(lesson2))
                .andExpect(jsonPath("$.conflictingLessons[1].studentName").value("Student Two"))
                .andExpect(jsonPath("$.conflictingLessons[1].carName").value("Car Y"));

        assertThat(activeRows("weekends")).isZero();
        assertThat(searchSlotIds(true)).hasSize(4);
    }

    @Test
    void create_forDifferentInstructors_savesEachWeekendToItsOwnInstructor() throws Exception {
        // A has a lesson during B's weekend: it must not block a weekend of another instructor
        bookLesson(instructorA, carX, student1, "14:00", "15:00");

        createWeekends(
                weekend(instructorA, DATE, "09:00", "12:00"),
                weekend(instructorB, DATE, "13:00", "18:00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].instructorDto.id").value(instructorA))
                .andExpect(jsonPath("$[1].instructorDto.id").value(instructorB));

        assertThat(jdbcTemplate.queryForList(
                "SELECT instructor_id FROM weekends ORDER BY start_time", Long.class))
                .containsExactly(instructorA, instructorB);
    }

    @Test
    void create_forDifferentInstructors_checksBookedLessonsOfEachAndSavesNothing() throws Exception {
        long lessonOfA = bookLesson(instructorA, carX, student1, "10:00", "11:00");
        long lessonOfB = bookLesson(instructorB, carY, student2, "14:00", "15:00");

        createWeekends(
                weekend(instructorA, DATE, "09:00", "12:00"),
                weekend(instructorB, DATE, "13:00", "18:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.conflictingLessons", hasSize(2)))
                .andExpect(jsonPath("$.conflictingLessons[0].slotId").value(lessonOfA))
                .andExpect(jsonPath("$.conflictingLessons[0].instructorName").value("Instructor A"))
                .andExpect(jsonPath("$.conflictingLessons[1].slotId").value(lessonOfB))
                .andExpect(jsonPath("$.conflictingLessons[1].instructorName").value("Instructor B"));

        assertThat(activeRows("weekends")).isZero();
    }

    @Test
    void create_withEmptyList_returns400() throws Exception {
        createWeekends()
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("At least one weekend is required"));
    }

    @Test
    void create_overFreeSlotsOnly_isSavedAndHidesThem() throws Exception {
        insertFreeSlot(instructorA, carX, DATE, "10:00", "11:00");
        long outside = insertFreeSlot(instructorA, carX, DATE, "14:00", "15:00");

        createWeekends(weekend(instructorA, DATE, "09:00", "13:00"))
                .andExpect(status().isCreated());

        assertThat(searchSlotIds(false)).containsExactly(outside);
        assertThat(activeRows("schedule_slots")).isEqualTo(2);
    }

    @Test
    void update_toCoverBookedLesson_returns409AndKeepsOldInterval() throws Exception {
        long lesson = bookLesson(instructorA, carX, student1, "10:00", "11:00");
        long weekendId = createWeekendId(weekend(instructorA, DATE, "12:00", "14:00"));

        updateWeekend(weekendId, weekend(instructorA, DATE, "10:30", "14:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.conflictingLessons", hasSize(1)))
                .andExpect(jsonPath("$.conflictingLessons[0].slotId").value(lesson));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT start_time::text FROM weekends WHERE id = ?", String.class, weekendId)).isEqualTo("12:00:00");
    }

    @Test
    void update_withoutBookedLessonsInside_returns200() throws Exception {
        bookLesson(instructorA, carX, student1, "10:00", "11:00");
        long weekendId = createWeekendId(weekend(instructorA, DATE, "12:00", "14:00"));

        updateWeekend(weekendId, weekend(instructorA, DATE, "11:00", "14:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startTime", startsWith("11:00")));
    }
}
