package com.polezhaiev.avtodiva.auth;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import com.polezhaiev.avtodiva.model.auth.RoleName;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.in;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthIntegrationTest extends AbstractIntegrationTest {

    private static final String EMAIL = "student@avtodiva.test";

    private ResultActions register(String email, String password, String repeatPassword) throws Exception {
        return mockMvc.perform(post("/api/auth/registration")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                        "email", email,
                        "password", password,
                        "repeatPassword", repeatPassword,
                        "firstName", "Ivan",
                        "lastName", "Petrenko"
                ))));
    }

    @Test
    void registration_createsUserWithRoleUser_andLoginReturnsJwt() throws Exception {
        register(EMAIL, PASSWORD, PASSWORD).andExpect(status().isCreated());

        assertThat(userRepository.findByEmail(EMAIL)).hasValueSatisfying(user -> {
            assertThat(user.getPassword()).isNotEqualTo(PASSWORD); // stored hashed
            assertThat(user.getRoles()).extracting(role -> role.getName()).containsExactly(RoleName.ROLE_USER);
        });

        String token = login(EMAIL, PASSWORD);
        assertThat(token.split("\\.")).hasSize(3);
    }

    @Test
    void registration_withDuplicateEmail_returns409() throws Exception {
        register(EMAIL, PASSWORD, PASSWORD).andExpect(status().isCreated());

        register(EMAIL, PASSWORD, PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message", containsString(EMAIL)))
                .andExpect(jsonPath("$.path").value("/api/auth/registration"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void registration_withMismatchedPasswords_returns400() throws Exception {
        register(EMAIL, PASSWORD, "Other0ne!!")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message", containsString("Passwords don't match")));

        assertThat(userRepository.findByEmail(EMAIL)).isEmpty();
    }

    @Test
    void login_withWrongPassword_returns401() throws Exception {
        register(EMAIL, PASSWORD, PASSWORD).andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", EMAIL, "password", "Wrong0ne!!"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpoint_withoutToken_isRejected() throws Exception {
        mockMvc.perform(get("/api/students/all"))
                .andExpect(status().is(in(List.of(401, 403))));
    }

    @Test
    void protectedEndpoint_withInvalidToken_isRejected() throws Exception {
        mockMvc.perform(get("/api/students/all").header("Authorization", bearer("not.a.jwt")))
                .andExpect(status().is(in(List.of(401, 403))));
    }

    @Test
    void adminEndpoints_areForbiddenForRoleUser() throws Exception {
        register(EMAIL, PASSWORD, PASSWORD).andExpect(status().isCreated());
        long userId = userRepository.findByEmail(EMAIL).orElseThrow().getId();
        String userToken = login(EMAIL, PASSWORD);

        mockMvc.perform(put("/api/admin/users/{id}/roles", userId)
                        .header("Authorization", bearer(userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("roleNames", List.of("ROLE_ADMIN")))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/users/all").header("Authorization", bearer(userToken)))
                .andExpect(status().isForbidden());

        assertThat(userRepository.findByEmail(EMAIL).orElseThrow().getRoles())
                .extracting(role -> role.getName()).containsExactly(RoleName.ROLE_USER);
    }

    @Test
    void adminEndpoint_allowsRoleAdminToChangeRoles() throws Exception {
        String adminToken = adminToken();
        register(EMAIL, PASSWORD, PASSWORD).andExpect(status().isCreated());
        long userId = userRepository.findByEmail(EMAIL).orElseThrow().getId();

        mockMvc.perform(put("/api/admin/users/{id}/roles", userId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("roleNames", List.of("ROLE_INSTRUCTOR")))))
                .andExpect(status().isOk());

        JsonNode users = readJson(mockMvc.perform(get("/api/users/all")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn());
        JsonNode user = users.valueStream()
                .filter(node -> EMAIL.equals(node.get("email").asString()))
                .findFirst().orElseThrow();
        assertThat(user.get("roles").valueStream().map(role -> role.get("name").asString()).toList())
                .containsExactly("ROLE_INSTRUCTOR");
    }

    @Test
    void adminEndpoint_forUnknownUser_returns404() throws Exception {
        mockMvc.perform(put("/api/admin/users/{id}/roles", 999_999)
                        .header("Authorization", bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("roleNames", List.of("ROLE_USER")))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));
    }
}
