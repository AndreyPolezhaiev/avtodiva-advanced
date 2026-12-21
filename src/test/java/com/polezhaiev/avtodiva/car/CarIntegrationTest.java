package com.polezhaiev.avtodiva.car;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CarIntegrationTest extends AbstractIntegrationTest {

    @Test
    void getById_unknownCar_returns404() throws Exception {
        mockMvc.perform(get("/api/cars/{id}", 999_999).header("Authorization", bearer(adminToken())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Can't find car by id: 999999"))
                .andExpect(jsonPath("$.path").value("/api/cars/999999"));
    }
}
