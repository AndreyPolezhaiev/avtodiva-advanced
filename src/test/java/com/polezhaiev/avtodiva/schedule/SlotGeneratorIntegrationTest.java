package com.polezhaiev.avtodiva.schedule;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SlotGeneratorIntegrationTest extends AbstractIntegrationTest {

    private static final List<String[]> TEMPLATE = List.of(
            new String[]{"09:00", "10:00"},
            new String[]{"10:00", "11:00"},
            new String[]{"12:00", "13:00"}
    );

    private String token;
    private long instructorId;
    private long carId;

    @BeforeEach
    void setUp() throws Exception {
        token = adminToken();
        instructorId = createInstructor(token, "Instructor A");
        carId = createCar(token, "Car X");
    }

    private void setTemplate(long instructorId, List<String[]> intervals) throws Exception {
        long templateId = readJson(mockMvc.perform(get("/api/instructors/{id}/details", instructorId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn()).get("scheduleTemplate").get("id").asLong();

        List<Map<String, String>> body = intervals.stream()
                .map(interval -> Map.of("startTime", interval[0], "endTime", interval[1]))
                .toList();

        mockMvc.perform(put("/api/template/{id}", templateId)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("intervals", body))))
                .andExpect(status().isOk());
    }

    private void generate(int days, long... instructorIds) throws Exception {
        mockMvc.perform(post("/api/slot-generator/generate")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "instructorIds", java.util.Arrays.stream(instructorIds).boxed().toList(),
                                "carIds", List.of(carId),
                                "days", days))))
                .andExpect(status().isOk());
    }

    private ResultActions generateRaw(Map<String, Object> body) throws Exception {
        return mockMvc.perform(post("/api/slot-generator/generate")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)));
    }

    private static final String NOTHING_TO_GENERATE =
            "Can't generate slots: no cars or instructors found for the request";

    @Test
    void generate_whenNoCarsExist_returns400() throws Exception {
        mockMvc.perform(delete("/api/cars/{id}", carId).header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        generateRaw(Map.of("instructorIds", List.of(instructorId), "days", 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(NOTHING_TO_GENERATE))
                .andExpect(jsonPath("$.path").value("/api/slot-generator/generate"));
    }

    @Test
    void generate_withUnknownCarIds_returns400() throws Exception {
        generateRaw(Map.of("instructorIds", List.of(instructorId), "carIds", List.of(999_999), "days", 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(NOTHING_TO_GENERATE));
    }

    @Test
    void generate_whenNoInstructorsExist_returns400() throws Exception {
        mockMvc.perform(delete("/api/instructors/{id}", instructorId).header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        generateRaw(Map.of("carIds", List.of(carId), "days", 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(NOTHING_TO_GENERATE));
    }

    @Test
    void generate_withUnknownInstructorIds_returns400() throws Exception {
        setTemplate(instructorId, TEMPLATE); // an existing instructor that was NOT requested

        generateRaw(Map.of("instructorIds", List.of(999_999), "carIds", List.of(carId), "days", 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(NOTHING_TO_GENERATE));

        assertThat(slotsInDb()).isEmpty();
    }

    private record GeneratedSlot(long instructorId, LocalDate date, LocalTime start, LocalTime end, boolean booked) {
    }

    private List<GeneratedSlot> slotsInDb() {
        return jdbcTemplate.query("""
                        SELECT instructor_id, date, start_time, end_time, booked FROM schedule_slots
                        WHERE is_deleted = false AND car_id = ?
                        ORDER BY date, start_time
                        """,
                (rs, i) -> new GeneratedSlot(
                        rs.getLong("instructor_id"),
                        rs.getObject("date", LocalDate.class),
                        rs.getObject("start_time", LocalTime.class),
                        rs.getObject("end_time", LocalTime.class),
                        rs.getBoolean("booked")),
                carId);
    }

    @Test
    void generate_createsFreeSlotsForEveryTemplateIntervalAndDay() throws Exception {
        setTemplate(instructorId, TEMPLATE);
        LocalDate today = LocalDate.now();

        generate(3, instructorId);

        List<GeneratedSlot> slots = slotsInDb();
        assertThat(slots).hasSize(3 * TEMPLATE.size());
        assertThat(slots).allSatisfy(slot -> {
            assertThat(slot.instructorId()).isEqualTo(instructorId);
            assertThat(slot.booked()).isFalse();
        });
        assertThat(slots).extracting(GeneratedSlot::date, GeneratedSlot::start, GeneratedSlot::end)
                .containsExactly(
                        tuple(today, LocalTime.of(9, 0), LocalTime.of(10, 0)),
                        tuple(today, LocalTime.of(10, 0), LocalTime.of(11, 0)),
                        tuple(today, LocalTime.of(12, 0), LocalTime.of(13, 0)),
                        tuple(today.plusDays(1), LocalTime.of(9, 0), LocalTime.of(10, 0)),
                        tuple(today.plusDays(1), LocalTime.of(10, 0), LocalTime.of(11, 0)),
                        tuple(today.plusDays(1), LocalTime.of(12, 0), LocalTime.of(13, 0)),
                        tuple(today.plusDays(2), LocalTime.of(9, 0), LocalTime.of(10, 0)),
                        tuple(today.plusDays(2), LocalTime.of(10, 0), LocalTime.of(11, 0)),
                        tuple(today.plusDays(2), LocalTime.of(12, 0), LocalTime.of(13, 0)));
    }

    @Test
    void generate_repeatedCallContinuesAfterLastGeneratedDay() throws Exception {
        setTemplate(instructorId, TEMPLATE);
        LocalDate today = LocalDate.now();

        generate(2, instructorId);
        generate(2, instructorId);

        List<GeneratedSlot> slots = slotsInDb();
        assertThat(slots).hasSize(4 * TEMPLATE.size());
        assertThat(slots).extracting(GeneratedSlot::date).containsOnly(
                today, today.plusDays(1), today.plusDays(2), today.plusDays(3));
    }

    @Test
    void generate_withInstructorIds_generatesOnlyForRequestedInstructors() throws Exception {
        long other = createInstructor(token, "Instructor B");
        setTemplate(instructorId, TEMPLATE);
        setTemplate(other, TEMPLATE);

        generate(1, instructorId);

        assertThat(slotsInDb())
                .hasSize(TEMPLATE.size())
                .extracting(GeneratedSlot::instructorId).containsOnly(instructorId);
    }

    @Test
    void generate_withoutInstructorIds_generatesForAllInstructors() throws Exception {
        long other = createInstructor(token, "Instructor B");
        setTemplate(instructorId, TEMPLATE);
        setTemplate(other, TEMPLATE);

        generateRaw(Map.of("carIds", List.of(carId), "days", 1))
                .andExpect(status().isOk());

        assertThat(slotsInDb())
                .hasSize(2 * TEMPLATE.size())
                .extracting(GeneratedSlot::instructorId).containsOnly(instructorId, other);
    }

    @Test
    void generate_skipsInstructorWithoutTemplateIntervals() throws Exception {
        long withoutTemplate = createInstructor(token, "Instructor Without Template");
        setTemplate(instructorId, TEMPLATE);

        generate(2, instructorId, withoutTemplate);

        assertThat(slotsInDb())
                .hasSize(2 * TEMPLATE.size())
                .extracting(GeneratedSlot::instructorId).containsOnly(instructorId);
    }

    private void removeTemplate(long instructorId) {
        jdbcTemplate.update("UPDATE instructors SET schedule_template_id = NULL WHERE id = ?", instructorId);
    }

    @Test
    void generate_skipsInstructorWithoutTemplate() throws Exception {
        long withoutTemplate = createInstructor(token, "Instructor Without Template");
        removeTemplate(withoutTemplate);
        setTemplate(instructorId, TEMPLATE);

        generate(1, instructorId, withoutTemplate);

        assertThat(slotsInDb())
                .hasSize(TEMPLATE.size())
                .extracting(GeneratedSlot::instructorId).containsOnly(instructorId);
    }

    @Test
    void generate_whenNoInstructorHasTemplate_returns400() throws Exception {
        removeTemplate(instructorId);

        generateRaw(Map.of("days", 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Can't generate slots: the instructors have no schedule template"));

        assertThat(slotsInDb()).isEmpty();
    }

    @Test
    void generate_createsSlotsInsideWeekendsButSearchHidesThem() throws Exception {
        setTemplate(instructorId, TEMPLATE);
        LocalDate dayOff = LocalDate.now().plusDays(1);
        mockMvc.perform(post("/api/weekends")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(List.of(Map.of(
                                "date", dayOff.toString(),
                                "startTime", "00:00",
                                "endTime", "23:59",
                                "instructorId", instructorId)))))
                .andExpect(status().isCreated());

        generate(3, instructorId);

        // the generator ignores weekends: the slots exist and reappear once the weekend is deleted
        assertThat(slotsInDb())
                .hasSize(3 * TEMPLATE.size())
                .extracting(GeneratedSlot::date).contains(dayOff);

        JsonNode found = readJson(mockMvc.perform(get("/api/schedule/search")
                        .header("Authorization", bearer(token))
                        .param("booked", "false"))
                .andExpect(status().isOk())
                .andReturn());
        List<LocalDate> visibleDates = new ArrayList<>();
        found.forEach(slot -> visibleDates.add(LocalDate.parse(slot.get("date").asString())));
        assertThat(visibleDates)
                .hasSize(2 * TEMPLATE.size())
                .doesNotContain(dayOff);
    }
}
