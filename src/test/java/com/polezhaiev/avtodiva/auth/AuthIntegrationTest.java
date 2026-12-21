package com.polezhaiev.avtodiva.auth;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import com.polezhaiev.avtodiva.model.auth.RoleName;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthIntegrationTest extends AbstractIntegrationTest {

    private static final String EMAIL = "student@avtodiva.test";

    @Value("${jwt.secret}")
    private String jwtSecret;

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

    private String registerAndLoginAsUser() throws Exception {
        register(EMAIL, PASSWORD, PASSWORD).andExpect(status().isCreated());
        return login(EMAIL, PASSWORD);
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
    void validToken_givesAccessToAuthenticatedEndpoint() throws Exception {
        String adminToken = adminToken();

        mockMvc.perform(get("/api/students/all").header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk());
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
    void request_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/students/all"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Authentication is required to access this resource"))
                .andExpect(jsonPath("$.path").value("/api/students/all"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void request_withInvalidToken_returns401() throws Exception {
        mockMvc.perform(get("/api/students/all").header("Authorization", bearer("not.a.jwt")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void request_withTokenSignedByAnotherKey_returns401() throws Exception {
        String forged = Jwts.builder()
                .subject("admin@avtodiva.test")
                .claim("roles", List.of("ROLE_ADMIN"))
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(
                        "another-secret-key-another-secret-key-0123456789".getBytes(StandardCharsets.UTF_8)))
                .compact();

        mockMvc.perform(get("/api/students/all").header("Authorization", bearer(forged)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void request_withExpiredToken_returns401() throws Exception {
        adminToken(); // the user exists, only the token is expired
        String expired = Jwts.builder()
                .subject("admin@avtodiva.test")
                .claim("roles", List.of("ROLE_ADMIN"))
                .issuedAt(new Date(System.currentTimeMillis() - 120_000))
                .expiration(new Date(System.currentTimeMillis() - 60_000))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                .compact();

        mockMvc.perform(get("/api/students/all").header("Authorization", bearer(expired)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void request_withTokenOfDeletedUser_returns401() throws Exception {
        String userToken = registerAndLoginAsUser();
        long userId = userRepository.findByEmail(EMAIL).orElseThrow().getId();

        mockMvc.perform(delete("/api/users/{id}", userId).header("Authorization", bearer(adminToken())))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/students/all").header("Authorization", bearer(userToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Authentication is required to access this resource"))
                .andExpect(jsonPath("$.path").value("/api/students/all"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void adminApi_withRoleUser_returns403() throws Exception {
        String userToken = registerAndLoginAsUser();
        long userId = userRepository.findByEmail(EMAIL).orElseThrow().getId();

        mockMvc.perform(put("/api/admin/users/{id}/roles", userId)
                        .header("Authorization", bearer(userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("roleNames", List.of("ROLE_ADMIN")))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        assertThat(userRepository.findByEmail(EMAIL).orElseThrow().getRoles())
                .extracting(role -> role.getName()).containsExactly(RoleName.ROLE_USER);
    }

    @Test
    void adminOnlyEndpoint_withRoleUser_returns403() throws Exception {
        String userToken = registerAndLoginAsUser();

        mockMvc.perform(get("/api/users/all").header("Authorization", bearer(userToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminApi_withRoleAdmin_changesRoles() throws Exception {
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
    void adminApi_forUnknownUser_returns404() throws Exception {
        mockMvc.perform(put("/api/admin/users/{id}/roles", 999_999)
                        .header("Authorization", bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("roleNames", List.of("ROLE_USER")))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));
    }
}
