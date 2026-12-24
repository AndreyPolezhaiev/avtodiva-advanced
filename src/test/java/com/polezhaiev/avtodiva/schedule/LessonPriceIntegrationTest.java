package com.polezhaiev.avtodiva.schedule;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The slot keeps the car's lesson price as it was at booking time. */
class LessonPriceIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDate DATE = LocalDate.now().plusDays(7);

    private String token;
    private long instructor;
    private long carX;
    private long carY;
    private long student1;
    private long student2;

    @BeforeEach
    void setUp() throws Exception {
        token = adminToken();
        instructor = createInstructor(token, "Instructor A");
        carX = createCar(token, "Car X");
        carY = createCar(token, "Car Y");
        setCarPrice(carX, "Car X", "500.50");
        setCarPrice(carY, "Car Y", "700.00");
        student1 = createStudent(token, "Student One", "380500000001");
        student2 = createStudent(token, "Student Two", "380500000002");
    }

    private void setCarPrice(long carId, String name, String price) throws Exception {
        mockMvc.perform(put("/api/cars/{id}", carId)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", name, "lessonPrice", new BigDecimal(price)))))
                .andExpect(status().isOk());
    }

    private Map<String, Object> slot(long carId, Long studentId) {
        Map<String, Object> body = new HashMap<>();
        body.put("date", DATE.toString());
        body.put("startTime", "10:00");
        body.put("endTime", "11:00");
        body.put("instructorId", instructor);
        body.put("carId", carId);
        body.put("studentId", studentId);
        return body;
    }

    private long createLesson(long carId, long studentId) throws Exception {
        return readJson(mockMvc.perform(post("/api/schedule")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(slot(carId, studentId))))
                .andExpect(status().isCreated())
                .andReturn()).get("id").asLong();
    }

    private ResultActions updateSlot(long id, Map<String, Object> body) throws Exception {
        return mockMvc.perform(put("/api/schedule/{id}", id)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isOk());
    }

    private void assertPriceInDb(long slotId, String expected) {
        BigDecimal actual = jdbcTemplate.queryForObject(
                "SELECT lesson_price FROM schedule_slots WHERE id = ?", BigDecimal.class, slotId);
        if (expected == null) {
            assertThat(actual).isNull();
        } else {
            assertThat(actual).isEqualByComparingTo(expected);
        }
    }

    @Test
    void create_copiesCarPriceAndReturnsIt() throws Exception {
        long id = createLesson(carX, student1);

        assertPriceInDb(id, "500.50");
        mockMvc.perform(get("/api/schedule/{id}", id).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lessonPrice").value(500.5));
    }

    @Test
    void bookFreeSlot_copiesCurrentCarPrice() throws Exception {
        long id = insertFreeSlot(instructor, carX, DATE, "10:00", "11:00");
        assertPriceInDb(id, null);

        updateSlot(id, slot(carX, student1)).andExpect(jsonPath("$.lessonPrice").value(500.5));

        assertPriceInDb(id, "500.50");
    }

    @Test
    void updateFreeSlotWithoutStudent_keepsPriceNull() throws Exception {
        long id = insertFreeSlot(instructor, carX, DATE, "10:00", "11:00");

        updateSlot(id, slot(carY, null));

        assertPriceInDb(id, null);
    }

    @Test
    void changeCarOfBookedLesson_takesPriceOfNewCar() throws Exception {
        long id = createLesson(carX, student1);

        updateSlot(id, slot(carY, student1)).andExpect(jsonPath("$.lessonPrice").value(700.0));

        assertPriceInDb(id, "700.00");
    }

    @Test
    void changeCarPrice_doesNotAffectBookedLessons() throws Exception {
        long id = createLesson(carX, student1);

        setCarPrice(carX, "Car X", "999.00");
        assertPriceInDb(id, "500.50");

        // neither do later edits of the lesson that keep the car, including replacing the student
        Map<String, Object> body = slot(carX, student1);
        body.put("description", "edited");
        updateSlot(id, body);
        assertPriceInDb(id, "500.50");

        updateSlot(id, slot(carX, student2));
        assertPriceInDb(id, "500.50");
    }

    @Test
    void removeStudentViaUpdate_clearsPrice_andRebookingTakesCurrentOne() throws Exception {
        long id = createLesson(carX, student1);

        updateSlot(id, slot(carX, null))
                .andExpect(jsonPath("$.booked").value(false))
                .andExpect(jsonPath("$.lessonPrice").isEmpty());
        assertPriceInDb(id, null);

        setCarPrice(carX, "Car X", "999.00");
        updateSlot(id, slot(carX, student1));
        assertPriceInDb(id, "999.00");
    }

    @Test
    void deleteLesson_clearsPrice() throws Exception {
        long id = createLesson(carX, student1);

        mockMvc.perform(delete("/api/schedule/{id}", id).header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        assertPriceInDb(id, null);
    }

    @Test
    void deleteStudent_clearsPriceOfReleasedSlots() throws Exception {
        long id = createLesson(carX, student1);

        mockMvc.perform(delete("/api/students/{id}", student1).header("Authorization", bearer(token)))
                .andExpect(status().is2xxSuccessful());

        assertPriceInDb(id, null);
    }
}
