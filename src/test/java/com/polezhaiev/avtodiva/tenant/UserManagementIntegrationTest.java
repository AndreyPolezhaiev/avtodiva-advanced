package com.polezhaiev.avtodiva.tenant;

import com.polezhaiev.avtodiva.exception.ConflictException;
import com.polezhaiev.avtodiva.model.auth.RoleName;
import com.polezhaiev.avtodiva.security.TenantContext;
import com.polezhaiev.avtodiva.service.user.UserService;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserManagementIntegrationTest extends AbstractTenantIntegrationTest {

    private static final String EMAIL = "employee@avtodiva.test";
    private static final String NEW_PASSWORD = "N3wPassw0rd!";

    @Autowired
    private UserService userService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private ResultActions create(String token, String email, List<String> roles) throws Exception {
        return call(token, POST, "/api/users", Map.of("email", email, "password", PASSWORD, "roles", roles));
    }

    private long createAdmin(String token, String email) throws Exception {
        return readJson(create(token, email, List.of("ROLE_ADMIN"))
                .andExpect(status().isCreated()).andReturn()).get("id").asLong();
    }

    private ResultActions changeRoles(String token, long userId, List<String> roles) throws Exception {
        return call(token, PUT, "/api/admin/users/" + userId + "/roles", Map.of("roleNames", roles));
    }

    private ResultActions deleteUser(String token, long userId) throws Exception {
        return call(token, DELETE, "/api/users/" + userId, null);
    }

    private ResultActions changePassword(String token, String current, String replacement) throws Exception {
        return call(token, PUT, "/api/users/me/password",
                Map.of("currentPassword", current, "newPassword", replacement));
    }

    private ResultActions tryLogin(String password) throws Exception {
        return call(null, POST, "/api/auth/login", Map.of("email", EMAIL, "password", password));
    }

    private ResultActions resetPassword(String token, long userId, String newPassword) throws Exception {
        return call(token, PUT, "/api/admin/users/" + userId + "/password", Map.of("newPassword", newPassword));
    }

    /** Time in tokens has a precision of seconds, so the password must be changed at least in the next one. */
    private static void waitForNextSecond() throws InterruptedException {
        Thread.sleep(1000 - System.currentTimeMillis() % 1000 + 5);
    }

    private void expectToken(String token, int expectedStatus) throws Exception {
        call(token, GET, "/api/cars/all", null).andExpect(status().is(expectedStatus));
    }

    // ---- creation ----

    @Test
    void createdEmployee_logsInWithTemporaryPassword_andSeesDataOfTheSameSchool() throws Exception {
        var beforeA = snapshot(a);

        // B is not the default school, so the employee can't get there by accident
        create(b.token(), EMAIL, List.of("ROLE_ADMIN"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.roles[0].name").value("ROLE_ADMIN"))
                .andExpect(jsonPath("$.password").doesNotExist());

        String token = login(EMAIL, PASSWORD);
        call(token, GET, "/api/cars/all", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(b.car()));
        call(token, GET, "/api/users/all", null).andExpect(jsonPath("$.length()").value(2));
        assertThat(snapshot(a)).isEqualTo(beforeA);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ROLE_USER", "ROLE_INSTRUCTOR", "ROLE_ADMIN,ROLE_USER", "ROLE_UNKNOWN", ""})
    void creationWithOtherRoles_returns400(String roles) throws Exception {
        create(a.token(), EMAIL, roles.isEmpty() ? List.of() : List.of(roles.split(",")))
                .andExpect(status().isBadRequest());

        assertThat(userRepository.findByEmail(EMAIL)).isEmpty();
    }

    @Test
    void creationWithWeakPassword_returns400() throws Exception {
        call(a.token(), POST, "/api/users",
                Map.of("email", EMAIL, "password", "weak", "roles", List.of("ROLE_ADMIN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("password")));
    }

    @Test
    void creationWithEmailUsedInAnotherSchool_returns409() throws Exception {
        create(a.token(), "admin-B@avtodiva.test", List.of("ROLE_ADMIN")).andExpect(status().isConflict());
    }

    @Test
    void creationByNonAdmin_returns403() throws Exception {
        String token = tokenFor(a.id(), "instructor@avtodiva.test", RoleName.ROLE_INSTRUCTOR);

        create(token, EMAIL, List.of("ROLE_ADMIN")).andExpect(status().isForbidden());
    }

    // ---- another school ----

    @Test
    void adminOfAnotherSchool_canNeitherCreateNorDeleteNorChangeUsers() throws Exception {
        // not the last admin of B, so only the school can be the reason of the refusal
        long employeeOfB = createAdmin(b.token(), EMAIL);
        var before = snapshot(b);

        deleteUser(a.token(), employeeOfB).andExpect(status().isNotFound());
        changeRoles(a.token(), employeeOfB, List.of("ROLE_INSTRUCTOR")).andExpect(status().isNotFound());
        // the school in the body is ignored
        long created = readJson(call(a.token(), POST, "/api/users", Map.of(
                "email", "injected@avtodiva.test", "password", PASSWORD, "roles", List.of("ROLE_ADMIN"),
                "schoolId", b.id(), "school", Map.of("id", b.id())))
                .andExpect(status().isCreated()).andReturn()).get("id").asLong();

        assertThat(schoolOf("users", created)).isEqualTo(a.id());
        assertThat(snapshot(b)).isEqualTo(before);
    }

    // ---- last admin ----

    @Test
    void deletingYourself_returns409_evenIfThereAreOtherAdmins() throws Exception {
        deleteUser(a.token(), a.adminId()).andExpect(status().isConflict());

        long second = createAdmin(a.token(), EMAIL);
        deleteUser(a.token(), a.adminId())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("You can't delete yourself"));

        // while another admin can be deleted
        deleteUser(a.token(), second).andExpect(status().isNoContent());
    }

    @Test
    void revokingAdminRole_isForbiddenOnlyForTheLastAdmin() throws Exception {
        // the admin of B must not be counted
        changeRoles(a.token(), a.adminId(), List.of())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("last administrator")));
        changeRoles(a.token(), a.adminId(), List.of("ROLE_ADMIN")).andExpect(status().isOk());

        long second = createAdmin(a.token(), EMAIL);
        changeRoles(a.token(), second, List.of()).andExpect(status().isOk());
        changeRoles(a.token(), a.adminId(), List.of()).andExpect(status().isConflict());
    }

    /** Through the API the only admin can only delete themselves, so the check is tested without it. */
    @Test
    void deletingLastAdmin_fails() {
        TenantContext.setSchoolId(a.id());

        assertThatThrownBy(() -> userService.deleteById(a.adminId(), -1L))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("last administrator");
        assertThat(userRepository.findById(a.adminId())).isPresent();
    }

    @Test
    void twoAdminsDeletingEachOtherSimultaneously_leaveOne() throws Exception {
        long first = a.adminId();
        long second = createAdmin(a.token(), EMAIL);
        TenantContext.setSchoolId(a.id());

        CompletableFuture<Void> concurrent = new TransactionTemplate(transactionManager).execute(tx -> {
            userService.deleteById(second, first);
            CompletableFuture<Void> other = CompletableFuture.runAsync(() -> {
                TenantContext.setSchoolId(a.id());
                try {
                    userService.deleteById(first, second);
                } finally {
                    TenantContext.clear();
                }
            });
            // waits until this transaction ends
            assertThatThrownBy(() -> other.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
            return other;
        });

        assertThatThrownBy(() -> concurrent.get(10, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(ConflictException.class);
        assertThat(userRepository.findAllBySchoolId(a.id())).extracting(user -> user.getId()).containsExactly(first);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ROLE_USER", "ROLE_INSTRUCTOR"})
    void rolesExceptAdmin_areNotAssigned(String role) throws Exception {
        long id = createAdmin(a.token(), EMAIL);

        changeRoles(a.token(), id, List.of(role)).andExpect(status().isBadRequest());
        changeRoles(a.token(), id, List.of("ROLE_ADMIN", role)).andExpect(status().isBadRequest());

        assertThat(userRepository.findById(id).orElseThrow().getRoles())
                .extracting(assigned -> assigned.getName()).containsExactly(RoleName.ROLE_ADMIN);
    }

    @Test
    void changingRolesWithoutList_returns400() throws Exception {
        call(a.token(), PUT, "/api/admin/users/" + a.adminId() + "/roles", Map.of())
                .andExpect(status().isBadRequest());
    }

    // ---- own password ----

    @ParameterizedTest
    @ValueSource(strings = {"ROLE_ADMIN", "ROLE_INSTRUCTOR", "ROLE_USER"})
    void passwordChange_withCorrectCurrentPassword_replacesIt(String role) throws Exception {
        String token = tokenFor(a.id(), EMAIL, RoleName.valueOf(role));

        changePassword(token, PASSWORD, NEW_PASSWORD).andExpect(status().isOk());

        tryLogin(PASSWORD).andExpect(status().isUnauthorized());
        tryLogin(NEW_PASSWORD).andExpect(status().isOk());
        // passwords of others are not affected
        login("admin-A@avtodiva.test", PASSWORD);
    }

    @Test
    void passwordChange_withWrongCurrentPassword_returns400() throws Exception {
        String token = tokenFor(a.id(), EMAIL, RoleName.ROLE_ADMIN);

        changePassword(token, "Wrong0ne!!", NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Current password is incorrect"));

        tryLogin(NEW_PASSWORD).andExpect(status().isUnauthorized());
        tryLogin(PASSWORD).andExpect(status().isOk());
    }

    @Test
    void passwordChange_invalidatesOldTokens_butNotTheNewOne() throws Exception {
        String oldToken = tokenFor(a.id(), EMAIL, RoleName.ROLE_ADMIN);
        expectToken(oldToken, 200);
        waitForNextSecond();

        changePassword(oldToken, PASSWORD, NEW_PASSWORD).andExpect(status().isOk());
        // usually within the same second as the change
        String newToken = login(EMAIL, NEW_PASSWORD);

        call(oldToken, GET, "/api/cars/all", null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Authentication is required to access this resource"));
        expectToken(newToken, 200);
        // this user has not changed the password
        expectToken(a.token(), 200);
    }

    /** The change at .999 of a second, the token is issued in the same second, i.e. its iat is "earlier". */
    @Test
    void tokenIssuedInTheSecondOfPasswordChange_isAccepted() throws Exception {
        String token = tokenFor(a.id(), EMAIL, RoleName.ROLE_ADMIN);
        long issuedAt = objectMapper.readTree(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[1]))
                .get("iat").asLong();
        String setChangedAt = "UPDATE users SET password_changed_at = to_timestamp(?) WHERE email = ?";

        jdbcTemplate.update(setChangedAt, issuedAt + 0.999, EMAIL);
        expectToken(token, 200);

        jdbcTemplate.update(setChangedAt, issuedAt + 1.0, EMAIL);
        expectToken(token, 401);
    }

    // ---- password reset by admin ----

    @Test
    void passwordReset_invalidatesOldTokensAndPasswordOfEmployee() throws Exception {
        long id = createAdmin(a.token(), EMAIL);
        String oldToken = login(EMAIL, PASSWORD);
        expectToken(oldToken, 200);
        waitForNextSecond();

        resetPassword(a.token(), id, NEW_PASSWORD).andExpect(status().isOk());

        expectToken(oldToken, 401);
        tryLogin(PASSWORD).andExpect(status().isUnauthorized());
        expectToken(login(EMAIL, NEW_PASSWORD), 200);
        expectToken(a.token(), 200);
    }

    @Test
    void passwordReset_forUserOfAnotherSchool_returns404() throws Exception {
        var before = snapshot(b);

        resetPassword(a.token(), b.adminId(), NEW_PASSWORD).andExpect(status().isNotFound());

        assertThat(snapshot(b)).isEqualTo(before);
    }

    @Test
    void passwordReset_forYourself_returns400() throws Exception {
        var before = snapshot(a);

        resetPassword(a.token(), a.adminId(), NEW_PASSWORD).andExpect(status().isBadRequest());

        assertThat(snapshot(a)).isEqualTo(before);
    }

    @Test
    void passwordReset_byNonAdmin_returns403() throws Exception {
        String token = tokenFor(a.id(), EMAIL, RoleName.ROLE_INSTRUCTOR);

        resetPassword(token, a.adminId(), NEW_PASSWORD).andExpect(status().isForbidden());

        login("admin-A@avtodiva.test", PASSWORD);
    }

    @Test
    void passwordReset_toWeakPassword_returns400() throws Exception {
        long id = createAdmin(a.token(), EMAIL);

        resetPassword(a.token(), id, "weak").andExpect(status().isBadRequest());

        tryLogin(PASSWORD).andExpect(status().isOk());
    }

    @Test
    void passwordChange_toWeakPassword_returns400() throws Exception {
        String token = tokenFor(a.id(), EMAIL, RoleName.ROLE_ADMIN);

        changePassword(token, PASSWORD, "weak").andExpect(status().isBadRequest());

        tryLogin(PASSWORD).andExpect(status().isOk());
    }
}
