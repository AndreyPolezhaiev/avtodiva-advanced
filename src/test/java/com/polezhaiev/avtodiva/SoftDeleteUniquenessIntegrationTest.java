package com.polezhaiev.avtodiva;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Unique values of soft-deleted rows can be reused, values of active rows can't. */
class SoftDeleteUniquenessIntegrationTest extends AbstractIntegrationTest {

    private static final String PHONE = "380501234567";
    private static final String EMAIL = "reused@avtodiva.test";

    private ResultActions postStudent(String token, String name) throws Exception {
        return mockMvc.perform(post("/api/students")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", name, "phoneNumber", PHONE))));
    }

    private ResultActions createUser(String token) throws Exception {
        return mockMvc.perform(post("/api/users")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                        "email", EMAIL,
                        "password", PASSWORD,
                        "roles", List.of("ROLE_ADMIN")))));
    }

    @Test
    void studentPhone_canBeReusedAfterDeletion_butNotWhileActive() throws Exception {
        String token = adminToken();
        long firstId = createStudent(token, "First", PHONE);
        postStudent(token, "Duplicate").andExpect(status().isConflict());

        mockMvc.perform(delete("/api/students/{id}", firstId).header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        postStudent(token, "Second").andExpect(status().isCreated());
        postStudent(token, "Duplicate").andExpect(status().isConflict());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM students WHERE phone_number = ?", Integer.class, PHONE)).isEqualTo(2);
    }

    @Test
    void userEmail_canBeReusedAfterDeletion_butNotWhileActive() throws Exception {
        String token = adminToken();
        createUser(token).andExpect(status().isCreated());
        createUser(token).andExpect(status().isConflict());
        long firstId = userRepository.findByEmail(EMAIL).orElseThrow().getId();

        mockMvc.perform(delete("/api/users/{id}", firstId).header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        createUser(token).andExpect(status().isCreated());
        createUser(token).andExpect(status().isConflict());

        assertThat(userRepository.findByEmail(EMAIL).orElseThrow().getId()).isNotEqualTo(firstId);
        assertThat(login(EMAIL, PASSWORD)).isNotBlank();
    }
}
