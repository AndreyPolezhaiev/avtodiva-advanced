package com.polezhaiev.avtodiva.instructor;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InstructorIntegrationTest extends AbstractIntegrationTest {

    private String token;
    private long instructorId;

    @BeforeEach
    void setUp() throws Exception {
        token = adminToken();
        instructorId = createInstructor(token, "Instructor A");
    }

    private ResultActions rename(long id, String name) throws Exception {
        return mockMvc.perform(put("/api/instructors/{id}", id)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", name))));
    }

    private ResultActions details(long id) throws Exception {
        return mockMvc.perform(get("/api/instructors/{id}/details", id).header("Authorization", bearer(token)));
    }

    private ResultActions deleteInstructor(long id) throws Exception {
        return mockMvc.perform(delete("/api/instructors/{id}", id).header("Authorization", bearer(token)));
    }

    private boolean isDeleted(String table, long id) {
        return jdbcTemplate.queryForObject("SELECT is_deleted FROM " + table + " WHERE id = ?", Boolean.class, id);
    }

    // ---- names ----

    @Test
    void rename_toNameOfAnotherInstructor_returns409() throws Exception {
        long other = createInstructor(token, "Instructor B");

        rename(other, "instructor a")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Instructor with name 'instructor a' already exists!"));
    }

    @Test
    void rename_toOwnOrFreeName_returns200() throws Exception {
        rename(instructorId, "Instructor A").andExpect(status().isOk());
        rename(instructorId, "INSTRUCTOR A").andExpect(status().isOk());
        rename(instructorId, "Instructor C").andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Instructor C"));
    }

    // ---- schedule template ----

    @Test
    void template_isDeletedTogetherWithInstructor() throws Exception {
        long templateId = jdbcTemplate.queryForObject(
                "SELECT schedule_template_id FROM instructors WHERE id = ?", Long.class, instructorId);
        details(instructorId).andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleTemplate.id").value(templateId));

        deleteInstructor(instructorId).andExpect(status().isNoContent());

        assertThat(isDeleted("schedule_template", templateId)).isTrue();
    }

    @Test
    void instructorWithoutTemplate_canBeReadAndDeleted() throws Exception {
        jdbcTemplate.update("UPDATE instructors SET schedule_template_id = NULL WHERE id = ?", instructorId);

        details(instructorId).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Instructor A"))
                .andExpect(jsonPath("$.scheduleTemplate").isEmpty());
        deleteInstructor(instructorId).andExpect(status().isNoContent());

        assertThat(isDeleted("instructors", instructorId)).isTrue();
    }
}
