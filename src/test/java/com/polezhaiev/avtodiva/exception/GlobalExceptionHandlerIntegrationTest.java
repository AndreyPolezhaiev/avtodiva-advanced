package com.polezhaiev.avtodiva.exception;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
@Import(GlobalExceptionHandlerIntegrationTest.FailingController.class)
class GlobalExceptionHandlerIntegrationTest extends AbstractIntegrationTest {

    static final String SECRET_DETAILS = "ERROR: duplicate key value violates unique constraint \"users_pkey\" "
            + "SQL [insert into users (email,password) values (?,?)]";

    /** Test-only endpoint that fails the way an unexpected DB/driver error would. */
    @RestController
    static class FailingController {
        @GetMapping("/api/test/unexpected-failure")
        String fail() {
            throw new IllegalStateException("wrapper", new java.sql.SQLException(SECRET_DETAILS));
        }
    }

    @Test
    void unexpectedException_returnsNeutral500_andLogsFullError(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/api/test/unexpected-failure").header("Authorization", bearer(adminToken())))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value("Internal server error"))
                .andExpect(jsonPath("$.path").value("/api/test/unexpected-failure"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(content().string(not(containsString("SQL"))))
                .andExpect(content().string(not(containsString("users_pkey"))))
                .andExpect(content().string(not(containsString("Exception"))))
                .andExpect(content().string(not(containsString("java."))))
                .andExpect(content().string(not(containsString("wrapper"))));

        // full error with cause and stack trace goes to the log
        assertThat(output.getAll())
                .contains("Unhandled exception on GET /api/test/unexpected-failure")
                .contains("java.lang.IllegalStateException: wrapper")
                .contains("Caused by: java.sql.SQLException: " + SECRET_DETAILS)
                .contains("at com.polezhaiev.avtodiva.exception.GlobalExceptionHandlerIntegrationTest$FailingController.fail");
    }

    @Test
    void malformedJson_returns400_withoutParserDetails() throws Exception {
        mockMvc.perform(post("/api/students")
                        .header("Authorization", bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Olena\", \"phoneNumber\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"))
                .andExpect(content().string(not(containsString("jackson"))));
    }
}
