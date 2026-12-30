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
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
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

    /** ROLE_USER is no longer assigned, but such users may still exist in the DB. */
    private String loginAsUser() throws Exception {
        return tokenFor(EMAIL, RoleName.ROLE_USER);
    }

    @Test
    void openRegistration_noLongerExists() throws Exception {
        mockMvc.perform(post("/api/auth/registration")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", EMAIL,
                                "password", PASSWORD,
                                "repeatPassword", PASSWORD,
                                "firstName", "Ivan",
                                "lastName", "Petrenko"))))
                .andExpect(status().isNotFound());

        assertThat(userRepository.findByEmail(EMAIL)).isEmpty();
    }

    @Test
    void login_returnsJwt() throws Exception {
        assertThat(loginAsUser().split("\\.")).hasSize(3);
    }

    @Test
    void validToken_givesAccessToAuthenticatedEndpoint() throws Exception {
        String adminToken = adminToken();

        mockMvc.perform(get("/api/students/all").header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk());
    }

    @Test
    void login_withWrongPassword_returns401() throws Exception {
        loginAsUser();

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
        String userToken = loginAsUser();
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
        String userToken = loginAsUser();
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
        String userToken = loginAsUser();

        mockMvc.perform(get("/api/users/all").header("Authorization", bearer(userToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminApi_withRoleAdmin_assignsOnlyRoleAdmin() throws Exception {
        String adminToken = adminToken();
        loginAsUser();
        long userId = userRepository.findByEmail(EMAIL).orElseThrow().getId();

        mockMvc.perform(put("/api/admin/users/{id}/roles", userId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("roleNames", List.of("ROLE_INSTRUCTOR")))))
                .andExpect(status().isBadRequest());
        assertThat(rolesOf(EMAIL, adminToken)).containsExactly("ROLE_USER");

        mockMvc.perform(put("/api/admin/users/{id}/roles", userId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("roleNames", List.of("ROLE_ADMIN")))))
                .andExpect(status().isOk());
        assertThat(rolesOf(EMAIL, adminToken)).containsExactly("ROLE_ADMIN");
    }

    private List<String> rolesOf(String email, String adminToken) throws Exception {
        JsonNode users = readJson(mockMvc.perform(get("/api/users/all")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn());
        JsonNode user = users.valueStream()
                .filter(node -> email.equals(node.get("email").asString()))
                .findFirst().orElseThrow();
        return user.get("roles").valueStream().map(role -> role.get("name").asString()).toList();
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
