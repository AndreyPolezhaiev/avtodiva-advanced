package com.polezhaiev.avtodiva.schedule;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ScheduleSlotIntegrationTest extends AbstractIntegrationTest {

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

    private Map<String, Object> slot(long instructorId, long carId, Long studentId, String start, String end) {
        Map<String, Object> body = new HashMap<>();
        body.put("date", DATE.toString());
        body.put("startTime", start);
        body.put("endTime", end);
        body.put("instructorId", instructorId);
        body.put("carId", carId);
        body.put("studentId", studentId);
        return body;
    }

    private ResultActions createSlot(Map<String, Object> body) throws Exception {
        return mockMvc.perform(post("/api/schedule")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)));
    }

    private long createSlotId(Map<String, Object> body) throws Exception {
        return readJson(createSlot(body).andExpect(status().isCreated()).andReturn()).get("id").asLong();
    }

    private ResultActions updateSlot(long id, Map<String, Object> body) throws Exception {
        return mockMvc.perform(put("/api/schedule/{id}", id)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)));
    }

    private int activeSlotCount() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM schedule_slots WHERE is_deleted = false", Integer.class);
    }

    @Test
    void create_bookedSlot_returns201() throws Exception {
        createSlot(slot(instructorA, carX, student1, "10:00", "11:00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.date").value(DATE.toString()))
                .andExpect(jsonPath("$.booked").value(true))
                .andExpect(jsonPath("$.instructorDto.id").value(instructorA))
                .andExpect(jsonPath("$.carDto.id").value(carX))
                .andExpect(jsonPath("$.studentDto.id").value(student1));

        assertThat(activeSlotCount()).isEqualTo(1);
    }

    @Test
    void create_withMissingRequiredFields_returns400() throws Exception {
        Map<String, Object> body = slot(instructorA, carX, student1, "10:00", "11:00");
        body.remove("carId");

        createSlot(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("carId")));
    }

    @Test
    void create_withSameInstructorOverlappingTimeDifferentCar_returns409() throws Exception {
        createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));

        createSlot(slot(instructorA, carY, student2, "10:30", "11:30"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("That car or instructor is already busy at this time!"))
                .andExpect(jsonPath("$.path").value("/api/schedule"));

        assertThat(activeSlotCount()).isEqualTo(1);
    }

    @Test
    void create_withSameCarOverlappingTimeDifferentInstructor_returns409() throws Exception {
        createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));

        createSlot(slot(instructorB, carX, student2, "10:30", "11:30"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("That car or instructor is already busy at this time!"));

        assertThat(activeSlotCount()).isEqualTo(1);
    }

    @ParameterizedTest(name = "{0}-{1} overlaps 10:00-11:00")
    @CsvSource({
            "10:30, 11:30",  // starts inside
            "09:30, 10:30",  // ends inside
            "10:15, 10:45",  // fully inside
            "09:00, 12:00"   // fully covers
    })
    void create_withOverlappingTime_returns409(String start, String end) throws Exception {
        createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));

        createSlot(slot(instructorA, carY, student2, start, end))
                .andExpect(status().isConflict());
    }

    @Test
    void create_slotStartingWhenAnotherEnds_isNotAConflict() throws Exception {
        createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));

        createSlot(slot(instructorA, carX, student2, "11:00", "12:00"))
                .andExpect(status().isCreated());
    }

    @Test
    void create_slotEndingWhenAnotherStarts_isNotAConflict() throws Exception {
        createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));

        createSlot(slot(instructorA, carX, student2, "09:00", "10:00"))
                .andExpect(status().isCreated());
    }

    @Test
    void create_sameTimeWithDifferentInstructorAndCar_isNotAConflict() throws Exception {
        createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));

        createSlot(slot(instructorB, carY, student2, "10:00", "11:00"))
                .andExpect(status().isCreated());
    }

    @Test
    void create_duringInstructorWeekend_returns409() throws Exception {
        mockMvc.perform(post("/api/weekends")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(List.of(Map.of(
                                "date", DATE.toString(),
                                "startTime", "09:00",
                                "endTime", "13:00",
                                "instructorId", instructorA)))))
                .andExpect(status().isCreated());

        createSlot(slot(instructorA, carX, student1, "10:00", "11:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The slot falls during off/non-working hours!"));
    }

    @Test
    void update_withUnchangedTime_doesNotConflictWithItself_returns200() throws Exception {
        long id = createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));

        Map<String, Object> body = slot(instructorA, carX, student1, "10:00", "11:00");
        body.put("description", "moved to the city center");

        updateSlot(id, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.description").value("moved to the city center"));
    }

    @Test
    void update_shiftingOverlapsOnlyItself_doesNotConflict() throws Exception {
        long id = createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));

        updateSlot(id, slot(instructorA, carX, student1, "10:30", "11:30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startTime", containsString("10:30")));
    }

    @Test
    void update_intoAnotherBookedSlot_returns409() throws Exception {
        createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));
        long second = createSlotId(slot(instructorA, carX, student2, "12:00", "13:00"));

        updateSlot(second, slot(instructorA, carX, student2, "10:30", "11:30"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This instructor or car is already busy at this time!"));
    }

    // ---- booking an existing slot: key fields stay the same, only the student changes ----

    private void assertStudentInDb(long slotId, Long expectedStudentId) {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT student_id FROM schedule_slots WHERE id = ?", Long.class, slotId))
                .isEqualTo(expectedStudentId);
    }

    @Test
    void book_freeSlot_returns200() throws Exception {
        long id = insertFreeSlot(instructorA, carX, DATE, "10:00", "11:00");

        updateSlot(id, slot(instructorA, carX, student1, "10:00", "11:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.booked").value(true))
                .andExpect(jsonPath("$.studentDto.id").value(student1));
    }

    @Test
    void book_freeSlotDuringInstructorWeekend_returns409() throws Exception {
        long id = insertFreeSlot(instructorA, carX, DATE, "10:00", "11:00");
        mockMvc.perform(post("/api/weekends")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(List.of(Map.of(
                                "date", DATE.toString(),
                                "startTime", "09:00",
                                "endTime", "13:00",
                                "instructorId", instructorA)))))
                .andExpect(status().isCreated());

        updateSlot(id, slot(instructorA, carX, student1, "10:00", "11:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The slot falls during off/non-working hours!"));

        assertStudentInDb(id, null);
    }

    @Test
    void book_freeSlotWhenCarIsBusyWithAnotherInstructor_returns409() throws Exception {
        createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));
        long id = insertFreeSlot(instructorB, carX, DATE, "10:00", "11:00");

        updateSlot(id, slot(instructorB, carX, student2, "10:00", "11:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This instructor or car is already busy at this time!"));

        assertStudentInDb(id, null);
    }

    @Test
    void book_freeSlotWhenInstructorIsBusyWithAnotherCar_returns409() throws Exception {
        createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));
        long id = insertFreeSlot(instructorA, carY, DATE, "10:00", "11:00");

        updateSlot(id, slot(instructorA, carY, student2, "10:00", "11:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This instructor or car is already busy at this time!"));

        assertStudentInDb(id, null);
    }

    private static final String STUDENT_BUSY = "This student already has a lesson at this time!";

    @Test
    void book_freeSlotWhenStudentHasLessonWithAnotherInstructorAndCar_returns409() throws Exception {
        createSlotId(slot(instructorA, carX, student1, "07:00", "10:00"));
        long id = insertFreeSlot(instructorB, carY, DATE, "07:00", "10:00");

        updateSlot(id, slot(instructorB, carY, student1, "07:00", "10:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(STUDENT_BUSY));

        assertStudentInDb(id, null);
    }

    @Test
    void create_whenStudentHasLessonWithAnotherInstructorAndCar_returns409() throws Exception {
        createSlotId(slot(instructorA, carX, student1, "07:00", "10:00"));

        createSlot(slot(instructorB, carY, student1, "09:00", "12:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(STUDENT_BUSY));

        assertThat(activeSlotCount()).isEqualTo(1);
    }

    @Test
    void create_studentLessonsBackToBack_isNotAConflict() throws Exception {
        createSlotId(slot(instructorA, carX, student1, "07:00", "10:00"));

        createSlot(slot(instructorB, carY, student1, "10:00", "12:00"))
                .andExpect(status().isCreated());
    }

    @Test
    void update_replacingStudentWithOneBusyAtThisTime_returns409() throws Exception {
        createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));
        long id = createSlotId(slot(instructorB, carY, student2, "10:00", "11:00"));

        updateSlot(id, slot(instructorB, carY, student1, "10:00", "11:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(STUDENT_BUSY));

        assertStudentInDb(id, student2);
    }

    @Test
    void getById_unknownSlot_returns404() throws Exception {
        mockMvc.perform(get("/api/schedule/{id}", 999_999).header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Can't find slot by id: 999999"));
    }

    @Test
    void update_unknownSlot_returns404() throws Exception {
        updateSlot(999_999, slot(instructorA, carX, student1, "10:00", "11:00"))
                .andExpect(status().isNotFound());
    }

    @Test
    void delete_freesTheSlotButKeepsIt() throws Exception {
        long id = createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));

        mockMvc.perform(delete("/api/schedule/{id}", id).header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/schedule/{id}", id).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.booked").value(false))
                .andExpect(jsonPath("$.studentDto").doesNotExist())
                .andExpect(jsonPath("$.instructorDto.id").value(instructorA))
                .andExpect(jsonPath("$.carDto.id").value(carX));

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT is_deleted, booked, student_id FROM schedule_slots WHERE id = ?", id);
        assertThat(row.get("is_deleted")).isEqualTo(false);
        assertThat(row.get("booked")).isEqualTo(false);
        assertThat(row.get("student_id")).isNull();

        // the freed time can be booked again
        createSlot(slot(instructorB, carX, student2, "10:00", "11:00"))
                .andExpect(status().isCreated());
    }

    @Test
    void create_softDeletesOverlappingFreeSlotOfSameInstructorAndCar() throws Exception {
        long freeSlotId = 1_000_000L;
        jdbcTemplate.update("""
                INSERT INTO schedule_slots (id, date, start_time, end_time, instructor_id, car_id, booked, is_deleted)
                VALUES (?, ?, '10:00', '11:00', ?, ?, false, false)
                """, freeSlotId, DATE, instructorA, carX);

        createSlotId(slot(instructorA, carX, student1, "10:00", "11:00"));

        // row stays in the table, but is flagged and hidden from the API
        assertThat(jdbcTemplate.queryForObject(
                "SELECT is_deleted FROM schedule_slots WHERE id = ?", Boolean.class, freeSlotId)).isTrue();
        mockMvc.perform(get("/api/schedule/{id}", freeSlotId).header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());

        JsonNode found = readJson(mockMvc.perform(get("/api/schedule/search")
                        .header("Authorization", bearer(token))
                        .param("instructorIds", String.valueOf(instructorA))
                        .param("dateFrom", DATE.toString())
                        .param("dateTo", DATE.toString()))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(found.size()).isEqualTo(1);
        assertThat(found.get(0).get("booked").asBoolean()).isTrue();
    }
}
