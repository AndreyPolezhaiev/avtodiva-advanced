package com.polezhaiev.avtodiva.tenant;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import com.polezhaiev.avtodiva.model.auth.RoleName;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Two schools with the same set of data. All fixtures except free slots are created by the admin of the school. */
abstract class AbstractTenantIntegrationTest extends AbstractIntegrationTest {

    protected static final LocalDate DATE = LocalDate.now().plusDays(7);

    private static final List<String> TENANT_TABLES = List.of(
            "users", "instructors", "cars", "students", "schedule_template", "schedule_slots", "weekends");

    protected record SchoolData(long id, String token, long adminId, long instructor, long template, long car,
                                long student, long lesson, long freeSlot, long weekend) {
    }

    protected SchoolData a;
    protected SchoolData b;

    @BeforeEach
    void createSchools() throws Exception {
        a = createSchoolData(DEFAULT_SCHOOL_ID, "A", "380500000001");
        long schoolB = jdbcTemplate.queryForObject(
                "INSERT INTO schools (name, slug) VALUES ('School B', 'school-b') RETURNING id", Long.class);
        b = createSchoolData(schoolB, "B", "380500000002");
    }

    /** Lesson 10-11, free slot 12-13, weekend 15-16. */
    private SchoolData createSchoolData(long schoolId, String suffix, String phone) throws Exception {
        String email = "admin-" + suffix + "@avtodiva.test";
        String token = tokenFor(schoolId, email, RoleName.ROLE_ADMIN);
        long instructor = createInstructor(token, "Instructor " + suffix);
        long template = jdbcTemplate.queryForObject(
                "SELECT schedule_template_id FROM instructors WHERE id = ?", Long.class, instructor);
        call(token, HttpMethod.PUT, "/api/template/" + template,
                Map.of("intervals", List.of(Map.of("startTime", "08:00", "endTime", "09:00"))))
                .andExpect(status().isOk());
        long car = createCar(token, "Car " + suffix);
        long student = createStudent(token, "Student " + suffix, phone);
        long lesson = readJson(call(token, HttpMethod.POST, "/api/schedule",
                slot(instructor, car, student, "10:00", "11:00"))
                .andExpect(status().isCreated()).andReturn()).get("id").asLong();
        long freeSlot = insertFreeSlot(instructor, car, DATE, "12:00", "13:00");
        long weekend = readJson(call(token, HttpMethod.POST, "/api/weekends",
                List.of(weekend(instructor, "15:00", "16:00")))
                .andExpect(status().isCreated()).andReturn()).get(0).get("id").asLong();
        long adminId = userRepository.findByEmail(email).orElseThrow().getId();
        return new SchoolData(schoolId, token, adminId, instructor, template, car, student, lesson, freeSlot, weekend);
    }

    protected static Map<String, Object> weekend(long instructor, String start, String end) {
        return new HashMap<>(Map.of(
                "date", DATE.toString(), "startTime", start, "endTime", end, "instructorId", instructor));
    }

    protected static Map<String, Object> slot(long instructor, long car, long student, String start, String end) {
        Map<String, Object> body = weekend(instructor, start, end);
        body.put("carId", car);
        body.put("studentId", student);
        return body;
    }

    protected ResultActions call(String token, HttpMethod method, String url, Object body) throws Exception {
        MockHttpServletRequestBuilder builder = request(method, url);
        if (token != null) {
            builder.header("Authorization", bearer(token));
        }
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(json(body));
        }
        return mockMvc.perform(builder);
    }

    /** Everything stored for the school, to check that nothing has changed. */
    protected Map<String, List<Map<String, Object>>> snapshot(SchoolData school) {
        Map<String, List<Map<String, Object>>> rows = new HashMap<>();
        for (String table : TENANT_TABLES) {
            rows.put(table, jdbcTemplate.queryForList(
                    "SELECT * FROM " + table + " WHERE school_id = ? ORDER BY id", school.id()));
        }
        rows.put("template_time_slots", jdbcTemplate.queryForList("""
                SELECT ts.* FROM template_time_slots ts JOIN schedule_template t ON t.id = ts.template_id
                WHERE t.school_id = ? ORDER BY ts.template_id, ts.start_time
                """, school.id()));
        rows.put("users_roles", jdbcTemplate.queryForList("""
                SELECT ur.* FROM users_roles ur JOIN users u ON u.id = ur.user_id
                WHERE u.school_id = ? ORDER BY ur.user_id, ur.role_id
                """, school.id()));
        return rows;
    }

    protected long schoolOf(String table, long id) {
        return jdbcTemplate.queryForObject("SELECT school_id FROM " + table + " WHERE id = ?", Long.class, id);
    }
}
