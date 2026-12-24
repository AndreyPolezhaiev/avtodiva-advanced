package com.polezhaiev.avtodiva.auth;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import com.polezhaiev.avtodiva.model.auth.RoleName;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The token identifies the user by id, and the authorities always come from the DB. */
class JwtIdentityIntegrationTest extends AbstractIntegrationTest {

    private static final String EMAIL = "user@avtodiva.test";

    @Value("${jwt.secret}")
    private String jwtSecret;

    private long userId(String email) {
        return userRepository.findByEmail(email).orElseThrow().getId();
    }

    /** An endpoint for admins only. */
    private ResultActions getAllUsers(String token) throws Exception {
        return mockMvc.perform(get("/api/users/all").header("Authorization", bearer(token)));
    }

    private void expectUnauthenticated(String token) throws Exception {
        getAllUsers(token)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Authentication is required to access this resource"));
    }

    private ResultActions changeRoles(String token, long userId, RoleName role) throws Exception {
        return mockMvc.perform(put("/api/admin/users/{id}/roles", userId)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("roleNames", List.of(role.name())))));
    }

    private void deleteUser(String adminToken, long userId) throws Exception {
        mockMvc.perform(delete("/api/users/{id}", userId).header("Authorization", bearer(adminToken)))
                .andExpect(status().isNoContent());
    }

    private static SecretKey key(String secret) {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    private String adminClaimToken(String subject, SecretKey key, long expiresInMillis) {
        return Jwts.builder()
                .subject(subject)
                .claim("roles", List.of("ROLE_ADMIN"))
                .issuedAt(new Date(System.currentTimeMillis() - 120_000))
                .expiration(new Date(System.currentTimeMillis() + expiresInMillis))
                .signWith(key)
                .compact();
    }

    @Test
    void token_containsUserIdAndRoles_butNoEmail() throws Exception {
        String token = tokenFor(EMAIL, RoleName.ROLE_USER, RoleName.ROLE_INSTRUCTOR);

        Claims claims = Jwts.parser().verifyWith(key(jwtSecret)).build().parseSignedClaims(token).getPayload();

        assertThat(claims.getSubject()).isEqualTo(String.valueOf(userId(EMAIL)));
        List<?> roles = claims.get("roles", List.class);
        assertThat(roles.stream().map(String::valueOf))
                .containsExactlyInAnyOrder("ROLE_USER", "ROLE_INSTRUCTOR");
        assertThat(claims.toString()).doesNotContain(EMAIL);
    }

    @Test
    void validToken_returns200() throws Exception {
        getAllUsers(tokenFor(EMAIL, RoleName.ROLE_ADMIN)).andExpect(status().isOk());
    }

    @Test
    void tokenOfDeletedUser_returns401_evenAfterEmailIsReused() throws Exception {
        String adminToken = adminToken();
        String oldToken = tokenFor(EMAIL, RoleName.ROLE_ADMIN);
        long oldId = userId(EMAIL);

        deleteUser(adminToken, oldId);
        expectUnauthenticated(oldToken);

        String newToken = tokenFor(EMAIL, RoleName.ROLE_ADMIN);
        assertThat(userId(EMAIL)).isNotEqualTo(oldId);
        expectUnauthenticated(oldToken);
        getAllUsers(newToken).andExpect(status().isOk());
    }

    @Test
    void tokenOfOldFormat_withEmailAsSubject_returns401() throws Exception {
        tokenFor(EMAIL, RoleName.ROLE_ADMIN);

        expectUnauthenticated(adminClaimToken(EMAIL, key(jwtSecret), 60_000));
    }

    @Test
    void tokenWithoutSubject_returns401() throws Exception {
        expectUnauthenticated(adminClaimToken(null, key(jwtSecret), 60_000));
    }

    @Test
    void expiredOrForgedToken_withIdOfExistingAdmin_returns401() throws Exception {
        tokenFor(EMAIL, RoleName.ROLE_ADMIN);
        String id = String.valueOf(userId(EMAIL));

        // the same token is accepted when properly signed and not expired
        getAllUsers(adminClaimToken(id, key(jwtSecret), 60_000)).andExpect(status().isOk());

        expectUnauthenticated(adminClaimToken(id, key(jwtSecret), -60_000));
        expectUnauthenticated(adminClaimToken(id, key("another-secret-key-another-secret-key-0123456789"), 60_000));
    }

    @Test
    void revokedAdminRole_isAppliedToAlreadyIssuedToken() throws Exception {
        String adminToken = adminToken();
        String oldToken = tokenFor(EMAIL, RoleName.ROLE_ADMIN);
        long userId = userId(EMAIL);
        changeRoles(oldToken, userId, RoleName.ROLE_ADMIN).andExpect(status().isOk());

        changeRoles(adminToken, userId, RoleName.ROLE_USER).andExpect(status().isOk());

        // the token still claims ROLE_ADMIN, but the DB doesn't
        changeRoles(oldToken, userId, RoleName.ROLE_ADMIN).andExpect(status().isForbidden());
    }
}
