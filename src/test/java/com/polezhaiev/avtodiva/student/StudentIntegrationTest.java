package com.polezhaiev.avtodiva.student;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class StudentIntegrationTest extends AbstractIntegrationTest {

    private String token;

    @BeforeEach
    void setUp() throws Exception {
        token = adminToken();
    }

    private ResultActions postStudent(String name, String phone) throws Exception {
        return mockMvc.perform(post("/api/students")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", name, "phoneNumber", phone))));
    }

    private ResultActions search(String param, String value) throws Exception {
        return mockMvc.perform(get("/api/students/search")
                .header("Authorization", bearer(token))
                .param(param, value));
    }

    @Test
    void create_normalizesPhoneNumberToDigits() throws Exception {
        postStudent("Olena Kovalenko", "+38 (050) 123-45-67")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.phoneNumber").value("380501234567"));
    }

    @Test
    void create_withDuplicatePhoneNumber_returns409() throws Exception {
        postStudent("Olena Kovalenko", "380501234567").andExpect(status().isCreated());

        // same digits in a different format are still a duplicate
        postStudent("Another Person", "+38 050 123 45 67")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message", containsString("380501234567")))
                .andExpect(jsonPath("$.path").value("/api/students"));
    }

    @Test
    void update_toPhoneNumberOfAnotherStudent_returns409() throws Exception {
        createStudent(token, "Olena Kovalenko", "380501234567");
        long secondId = createStudent(token, "Petro Shevchenko", "380671112233");

        mockMvc.perform(put("/api/students/{id}", secondId)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "Petro Shevchenko", "phoneNumber", "380501234567"))))
                .andExpect(status().isConflict());
    }

    private ResultActions update(long id, String name, String phone) throws Exception {
        return mockMvc.perform(put("/api/students/{id}", id)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", name, "phoneNumber", phone))));
    }

    @Test
    void update_nameWithSamePhoneNumber_returns200() throws Exception {
        long id = createStudent(token, "Olena Kovalenko", "380501234567");

        // also when the same number is formatted differently
        update(id, "Olena Petrenko", "+38 (050) 123-45-67")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Olena Petrenko"))
                .andExpect(jsonPath("$.phoneNumber").value("380501234567"));
    }

    @Test
    void update_toFreePhoneNumber_returns200() throws Exception {
        long id = createStudent(token, "Olena Kovalenko", "380501234567");

        update(id, "Olena Kovalenko", "380671112233")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneNumber").value("380671112233"));
    }

    @Test
    void create_withBlankName_returns400() throws Exception {
        postStudent("", "380501234567")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message", containsString("Student name can't be empty")));
    }

    @Test
    void getById_unknownStudent_returns404() throws Exception {
        mockMvc.perform(get("/api/students/{id}", 999_999).header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Can't find student by id: 999999"));
    }

    @Test
    void search_byName_isCaseInsensitiveAndPartial() throws Exception {
        createStudent(token, "Olena Kovalenko", "380501234567");
        createStudent(token, "Oleh Kovalchuk", "380671112233");
        createStudent(token, "Petro Shevchenko", "380931234000");

        search("name", "KOVAL")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].name", containsInAnyOrder("Olena Kovalenko", "Oleh Kovalchuk")));

        search("name", "petro")
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Petro Shevchenko"));
    }

    @Test
    void search_byPhone_matchesPartialDigitsIgnoringFormatting() throws Exception {
        createStudent(token, "Olena Kovalenko", "380501234567");
        createStudent(token, "Oleh Kovalchuk", "380671112233");

        search("phoneNumber", "050-123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Olena Kovalenko"));
    }

    @Test
    void search_byNameAndPhone_combinesFilters() throws Exception {
        createStudent(token, "Olena Kovalenko", "380501234567");
        createStudent(token, "Oleh Kovalchuk", "380671112233");

        mockMvc.perform(get("/api/students/search")
                        .header("Authorization", bearer(token))
                        .param("name", "koval")
                        .param("phoneNumber", "067"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Oleh Kovalchuk"));
    }
}
