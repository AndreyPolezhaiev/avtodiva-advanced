package com.polezhaiev.avtodiva.tenant;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Tokens of both schools are issued while the schools are active. */
class SchoolStatusIntegrationTest extends AbstractTenantIntegrationTest {

    private static final String EMAIL_A = "admin-A@avtodiva.test";
    private static final String EMAIL_B = "admin-B@avtodiva.test";

    private void setStatusOfB(String status) {
        jdbcTemplate.update("UPDATE schools SET status = ? WHERE id = ?", status, b.id());
    }

    private ResultActions tryLogin(String token, String email, String password) throws Exception {
        return call(token, POST, "/api/auth/login", Map.of("email", email, "password", password));
    }

    @ParameterizedTest
    @CsvSource({"PENDING, The school is awaiting activation", "BLOCKED, The school is blocked"})
    void usersOfInactiveSchool_get403_whileOtherSchoolWorks(String schoolStatus, String message) throws Exception {
        setStatusOfB(schoolStatus);

        tryLogin(null, EMAIL_B, PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value(message));
        // the token was issued before the status has changed
        for (var request : Map.<String, HttpMethod>of(
                "/api/cars/all", GET, "/api/cars", POST, "/api/users/all", GET,
                "/api/users/me/password", PUT).entrySet()) {
            call(b.token(), request.getValue(), request.getKey(), null)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403))
                    .andExpect(jsonPath("$.error").value("Forbidden"))
                    .andExpect(jsonPath("$.message").value(message))
                    .andExpect(jsonPath("$.path").value(request.getKey()));
        }

        call(a.token(), GET, "/api/cars/all", null).andExpect(status().isOk());
        login(EMAIL_A, PASSWORD);

        setStatusOfB("ACTIVE");
        call(b.token(), GET, "/api/cars/all", null).andExpect(status().isOk());
        login(EMAIL_B, PASSWORD);
    }

    @Test
    void wrongPassword_doesNotRevealStatus() throws Exception {
        setStatusOfB("BLOCKED");

        tryLogin(null, EMAIL_B, "Wrong0ne!!").andExpect(status().isUnauthorized());
    }

    @Test
    void staleTokenOfBlockedSchool_doesNotPreventLoginWithAnotherAccount() throws Exception {
        setStatusOfB("BLOCKED");

        tryLogin(b.token(), EMAIL_A, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void usersOfDeletedSchool_get401() throws Exception {
        jdbcTemplate.update("UPDATE schools SET is_deleted = true WHERE id = ?", b.id());

        tryLogin(null, EMAIL_B, PASSWORD).andExpect(status().isUnauthorized());
        call(b.token(), GET, "/api/cars/all", null).andExpect(status().isUnauthorized());
    }
}
