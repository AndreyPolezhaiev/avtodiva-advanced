package com.polezhaiev.avtodiva.tenant;

import com.polezhaiev.avtodiva.model.auth.RoleName;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Schools A and B with their data already exist when a new school is registered. */
class SchoolRegistrationIntegrationTest extends AbstractTenantIntegrationTest {

    private static final String SLUG = "new-school-3";
    private static final String EMAIL = "owner@new-school.test";

    private ResultActions register(String slug, String email) throws Exception {
        return call(null, POST, "/api/auth/register-school",
                Map.of("schoolName", "New school", "slug", slug, "email", email, "password", PASSWORD));
    }

    private int schoolsCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM schools", Integer.class);
    }

    @Test
    void registration_createsPendingSchoolWithAdmin_whoCanLogInOnlyAfterActivation() throws Exception {
        register(SLUG, EMAIL)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message", containsString("awaiting activation")))
                .andExpect(jsonPath("$.token").doesNotExist());

        Map<String, Object> school = jdbcTemplate.queryForMap("SELECT * FROM schools WHERE slug = ?", SLUG);
        assertThat(school).containsEntry("name", "New school").containsEntry("status", "PENDING");
        long schoolId = (Long) school.get("id");
        assertThat(userRepository.findAllBySchoolId(schoolId)).singleElement().satisfies(user -> {
            assertThat(user.getEmail()).isEqualTo(EMAIL);
            assertThat(user.getPassword()).isNotEqualTo(PASSWORD); // stored hashed
            assertThat(user.getRoles()).extracting(role -> role.getName()).containsExactly(RoleName.ROLE_ADMIN);
        });

        call(null, POST, "/api/auth/login", Map.of("email", EMAIL, "password", PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("The school is awaiting activation"));

        jdbcTemplate.update("UPDATE schools SET status = 'ACTIVE' WHERE id = ?", schoolId);

        String token = login(EMAIL, PASSWORD);
        for (String url : new String[]{"/api/cars/all", "/api/instructors/all", "/api/students/all",
                "/api/schedule/search", "/api/weekends/search", "/api/template/all"}) {
            var items = readJson(call(token, GET, url, null).andExpect(status().isOk()).andReturn());
            assertThat(items.isArray()).as(url).isTrue();
            assertThat(items.size()).as(url).isZero();
        }
        call(token, GET, "/api/users/all", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].email").value(EMAIL));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ab", "Upper", "with space", "under_score", "кирилиця", "dot.dot",
            "a23456789-123456789-123456789-123456789-123456789-1"})
    void invalidSlug_returns400(String slug) throws Exception {
        int before = schoolsCount();

        register(slug, EMAIL)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("slug")));

        assertThat(schoolsCount()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "a-1", "a23456789-123456789-123456789-123456789-123456789-"})
    void slugOfAllowedLength_isAccepted(String slug) throws Exception {
        register(slug, EMAIL).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @CsvSource({"schoolName, ' '", "email, not-an-email", "password, short", "password, nouppercase1!"})
    void otherInvalidFields_return400(String field, String value) throws Exception {
        int before = schoolsCount();
        Map<String, Object> body = new HashMap<>(
                Map.of("schoolName", "New school", "slug", SLUG, "email", EMAIL, "password", PASSWORD));
        body.put(field, value);
        call(null, POST, "/api/auth/register-school", body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString(field)));

        body.remove(field);
        call(null, POST, "/api/auth/register-school", body).andExpect(status().isBadRequest());

        assertThat(schoolsCount()).isEqualTo(before);
    }

    @Test
    void takenSlug_returns409() throws Exception {
        register("school-b", EMAIL).andExpect(status().isConflict());
        assertThat(userRepository.findByEmail(EMAIL)).isEmpty();

        // a school that is not activated yet also keeps its slug
        register(SLUG, EMAIL).andExpect(status().isCreated());
        register(SLUG, "another@new-school.test").andExpect(status().isConflict());
    }

    @Test
    void takenEmail_returns409AndCreatesNoSchool() throws Exception {
        int before = schoolsCount();

        register(SLUG, "admin-B@avtodiva.test")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("admin-B@avtodiva.test")));

        assertThat(schoolsCount()).isEqualTo(before);
    }

    @Test
    void slugOfDeletedSchool_canBeReused() throws Exception {
        jdbcTemplate.update("UPDATE schools SET is_deleted = true WHERE id = ?", b.id());

        register("school-b", EMAIL).andExpect(status().isCreated());
    }

    @Test
    void emailOfDeletedUser_canBeReused() throws Exception {
        jdbcTemplate.update("UPDATE users SET is_deleted = true WHERE id = ?", b.adminId());

        register(SLUG, "admin-B@avtodiva.test").andExpect(status().isCreated());
    }
}
