package com.polezhaiev.avtodiva.car;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CarIntegrationTest extends AbstractIntegrationTest {

    private String token;

    @BeforeEach
    void setUp() throws Exception {
        token = adminToken();
    }

    private ResultActions update(long id, String name, int price) throws Exception {
        return mockMvc.perform(put("/api/cars/{id}", id)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", name, "lessonPrice", price))));
    }

    @Test
    void getById_unknownCar_returns404() throws Exception {
        mockMvc.perform(get("/api/cars/{id}", 999_999).header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Can't find car by id: 999999"))
                .andExpect(jsonPath("$.path").value("/api/cars/999999"));
    }

    @Test
    void update_toNameOfAnotherCar_returns409AndChangesNothing() throws Exception {
        createCar(token, "Car X");
        long id = createCar(token, "Car Y");

        update(id, "car x", 900)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Car with name 'car x' already exists!"));

        assertThat(jdbcTemplate.queryForObject("SELECT name || '/' || lesson_price FROM cars WHERE id = ?",
                String.class, id)).isEqualTo("Car Y/500.00");
    }

    @Test
    void update_withOwnOrFreeName_returns200() throws Exception {
        long id = createCar(token, "Car X");

        update(id, "Car X", 900).andExpect(status().isOk()).andExpect(jsonPath("$.lessonPrice").value(900));
        update(id, "CAR X", 900).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("CAR X"));
        update(id, "Car Z", 900).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Car Z"));
    }

    @Test
    void update_priceOfCarWithAlreadyDuplicatedName_returns200() throws Exception {
        createCar(token, "Car X");
        long id = createCar(token, "Car Y");
        // could be done through the API before the check was added
        jdbcTemplate.update("UPDATE cars SET name = 'Car X' WHERE id = ?", id);

        update(id, "Car X", 900).andExpect(status().isOk());
    }
}
