package com.polezhaiev.avtodiva;

import com.polezhaiev.avtodiva.model.auth.Role;
import com.polezhaiev.avtodiva.model.auth.RoleName;
import com.polezhaiev.avtodiva.model.auth.User;
import com.polezhaiev.avtodiva.repository.SchoolRepository;
import com.polezhaiev.avtodiva.repository.auth.RoleRepository;
import com.polezhaiev.avtodiva.repository.auth.UserRepository;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base class for integration tests: full Spring context + MockMvc + real PostgreSQL in Docker.
 * <p>
 * The container is a JVM-wide singleton (started once, stopped by Ryuk at JVM exit), so the cached Spring
 * context can be shared between test classes. Every test starts from an empty database (roles from the
 * Liquibase migrations are kept).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    static {
        POSTGRES.start();
    }

    /** Ids of slots inserted directly into the DB, far from the ones produced by the sequence. */
    private long nextFreeSlotId = 1_000_000L;

    /** The school created by the Liquibase migrations. */
    protected static final long DEFAULT_SCHOOL_ID = 1L;

    protected static final String PASSWORD = "Passw0rd!";

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected RoleRepository roleRepository;

    @Autowired
    protected SchoolRepository schoolRepository;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE schedule_slots, weekends, template_time_slots, instructors, schedule_template,
                               students, cars, users_roles, users
                RESTART IDENTITY CASCADE
                """);
        jdbcTemplate.update("DELETE FROM schools WHERE id <> ?", DEFAULT_SCHOOL_ID);
    }

    protected String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    protected JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    /** Creates a user with the given roles directly in the DB and returns a JWT obtained via /api/auth/login. */
    protected String tokenFor(String email, RoleName... roleNames) throws Exception {
        return tokenFor(DEFAULT_SCHOOL_ID, email, roleNames);
    }

    protected String tokenFor(long schoolId, String email, RoleName... roleNames) throws Exception {
        User user = new User();
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setFirstName("Test");
        user.setLastName("User");
        user.setSchool(schoolRepository.getReferenceById(schoolId));
        Set<Role> roles = new java.util.HashSet<>();
        for (RoleName roleName : roleNames) {
            roles.add(roleRepository.findByName(roleName).orElseThrow());
        }
        user.setRoles(roles);
        userRepository.save(user);
        return login(email, PASSWORD);
    }

    protected String adminToken() throws Exception {
        return tokenFor("admin@avtodiva.test", RoleName.ROLE_ADMIN);
    }

    protected String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return readJson(result).get("token").asString();
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }

    // ---- fixtures created through the public API ----

    protected long createInstructor(String token, String name) throws Exception {
        return postForId(token, "/api/instructors", Map.of("name", name));
    }

    protected long createCar(String token, String name) throws Exception {
        return postForId(token, "/api/cars", Map.of("name", name, "lessonPrice", 500));
    }

    protected long createStudent(String token, String name, String phone) throws Exception {
        return postForId(token, "/api/students", Map.of("name", name, "phoneNumber", phone));
    }

    /** The API only creates booked slots, free ones come from the generator, so tests insert them directly. */
    protected long insertFreeSlot(long instructorId, long carId, LocalDate date, String start, String end) {
        long id = nextFreeSlotId++;
        jdbcTemplate.update("""
                INSERT INTO schedule_slots (id, date, start_time, end_time, instructor_id, car_id, booked, is_deleted, school_id)
                SELECT ?, ?, ?::time, ?::time, i.id, ?, false, false, i.school_id FROM instructors i WHERE i.id = ?
                """, id, date, start, end, carId, instructorId);
        return id;
    }

    private long postForId(String token, String url, Object body) throws Exception {
        MvcResult result = mockMvc.perform(post(url)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated())
                .andReturn();
        return readJson(result).get("id").asLong();
    }
}
