package com.polezhaiev.avtodiva.tenant;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Through the API the admin of school A neither sees nor changes anything of school B. */
class TenantIsolationIntegrationTest extends AbstractTenantIntegrationTest {

    private List<Long> ids(String token, String url) throws Exception {
        List<Long> ids = new ArrayList<>();
        readJson(call(token, GET, url, null).andExpect(status().isOk()).andReturn())
                .forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }

    private long idOf(SchoolData school, String resource) {
        return switch (resource) {
            case "cars" -> school.car();
            case "instructors" -> school.instructor();
            case "students" -> school.student();
            case "schedule" -> school.lesson();
            case "weekends" -> school.weekend();
            case "template" -> school.template();
            default -> throw new IllegalArgumentException(resource);
        };
    }

    /** A valid body that refers only to objects of the given school. */
    private Object updateBody(SchoolData school, String resource) {
        return switch (resource) {
            case "cars" -> Map.of("name", "Hacked", "lessonPrice", 1);
            case "instructors" -> Map.of("name", "Hacked");
            case "students" -> Map.of("name", "Hacked", "phoneNumber", "380999999999");
            case "schedule" -> slot(school.instructor(), school.car(), school.student(), "18:00", "19:00");
            case "weekends" -> weekend(school.instructor(), "18:00", "19:00");
            case "template" -> Map.of("intervals", List.of(Map.of("startTime", "01:00", "endTime", "02:00")));
            default -> throw new IllegalArgumentException(resource);
        };
    }

    // ---- lists ----

    @ParameterizedTest
    @CsvSource({
            "/api/cars/all, cars",
            "/api/instructors/all, instructors",
            "/api/students/all, students",
            "/api/students/search, students",
            "/api/students/search?name=student, students",
            "/api/schedule/search?booked=true, schedule",
            "/api/weekends/search, weekends",
            "/api/template/all, template"})
    void lists_containOnlyOwnObjects(String url, String resource) throws Exception {
        assertThat(ids(a.token(), url)).containsExactly(idOf(a, resource));
        assertThat(ids(b.token(), url)).containsExactly(idOf(b, resource));
    }

    @Test
    void slotSearch_containsOnlyOwnSlots_evenWithForeignFilters() throws Exception {
        assertThat(ids(a.token(), "/api/schedule/search")).containsExactly(a.lesson(), a.freeSlot());
        assertThat(ids(a.token(), "/api/schedule/search?booked=false")).containsExactly(a.freeSlot());
        assertThat(ids(a.token(), "/api/schedule/search?instructorIds=" + b.instructor())).isEmpty();
        assertThat(ids(a.token(), "/api/schedule/search?carIds=" + b.car())).isEmpty();
        assertThat(ids(a.token(), "/api/schedule/search?studentId=" + b.student())).isEmpty();
        assertThat(ids(a.token(), "/api/weekends/search?instructorIds=" + b.instructor())).isEmpty();
    }

    @Test
    void lookupsByForeignStudent_findNothing() throws Exception {
        for (String url : List.of("/api/schedule/last-booked?studentId=" + b.student(),
                "/api/students/byPhone?phoneNumber=380500000002")) {
            String foreign = call(a.token(), GET, url, null)
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(foreign).as(url).isEmpty();
            String own = call(b.token(), GET, url, null)
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(own).as(url).isNotEmpty();
        }
    }

    // ---- access by id ----

    static Stream<org.junit.jupiter.params.provider.Arguments> accessById() {
        return Stream.of("cars", "instructors", "students", "schedule", "weekends", "template")
                .flatMap(resource -> Stream.of(GET, PUT, DELETE)
                        // a template can only be updated by id
                        .filter(method -> !resource.equals("template") || method.equals(PUT))
                        .map(method -> arguments(method, resource)));
    }

    @ParameterizedTest
    @MethodSource("accessById")
    void foreignObjectById_returns404AndIsNotChanged(HttpMethod method, String resource) throws Exception {
        var before = snapshot(b);
        String url = "/api/" + resource + "/";

        call(a.token(), method, url + idOf(b, resource), method == PUT ? updateBody(a, resource) : null)
                .andExpect(status().isNotFound());

        assertThat(snapshot(b)).isEqualTo(before);
        // the same request is accepted for an own object, so 404 is caused by the school only
        call(a.token(), method, url + idOf(a, resource), method == PUT ? updateBody(a, resource) : null)
                .andExpect(status().is2xxSuccessful());
        assertThat(snapshot(b)).isEqualTo(before);
    }

    @Test
    void foreignInstructorDetails_returns404() throws Exception {
        call(a.token(), GET, "/api/instructors/" + b.instructor() + "/details", null)
                .andExpect(status().isNotFound());
    }

    // ---- references to objects of another school ----

    @ParameterizedTest
    @ValueSource(strings = {"instructorId", "carId", "studentId"})
    void slotWithForeignReference_returns404(String field) throws Exception {
        var beforeA = snapshot(a);
        var beforeB = snapshot(b);
        long foreignId = switch (field) {
            case "instructorId" -> b.instructor();
            case "carId" -> b.car();
            default -> b.student();
        };
        Map<String, Object> create = slot(a.instructor(), a.car(), a.student(), "20:00", "21:00");
        create.put(field, foreignId);
        call(a.token(), POST, "/api/schedule", create).andExpect(status().isNotFound());

        Map<String, Object> update = slot(a.instructor(), a.car(), a.student(), "10:00", "11:00");
        update.put(field, foreignId);
        call(a.token(), PUT, "/api/schedule/" + a.lesson(), update).andExpect(status().isNotFound());

        assertThat(snapshot(a)).isEqualTo(beforeA);
        assertThat(snapshot(b)).isEqualTo(beforeB);
    }

    @Test
    void slotOverForeignLessonOrWeekend_returns404InsteadOfRevealingConflict() throws Exception {
        for (String[] time : new String[][]{{"10:00", "11:00"}, {"15:00", "16:00"}}) {
            call(a.token(), POST, "/api/schedule",
                    slot(b.instructor(), b.car(), b.student(), time[0], time[1]))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void weekendForForeignInstructor_returns404() throws Exception {
        var before = snapshot(b);

        call(a.token(), POST, "/api/weekends", List.of(weekend(b.instructor(), "10:00", "11:00")))
                .andExpect(status().isNotFound());
        call(a.token(), PUT, "/api/weekends/" + a.weekend(), weekend(b.instructor(), "10:00", "11:00"))
                .andExpect(status().isNotFound());

        assertThat(snapshot(b)).isEqualTo(before);
    }

    // ---- generator ----

    @Test
    void generatorWithForeignIds_returns400AndCreatesNothing() throws Exception {
        var beforeA = snapshot(a);
        var beforeB = snapshot(b);

        for (Map<String, Object> body : List.<Map<String, Object>>of(
                Map.of("instructorIds", List.of(b.instructor()), "carIds", List.of(b.car()), "days", 2),
                Map.of("instructorIds", List.of(b.instructor()), "carIds", List.of(a.car()), "days", 2),
                Map.of("instructorIds", List.of(a.instructor()), "carIds", List.of(b.car()), "days", 2))) {
            call(a.token(), POST, "/api/slot-generator/generate", body).andExpect(status().isBadRequest());
        }

        assertThat(snapshot(a)).isEqualTo(beforeA);
        assertThat(snapshot(b)).isEqualTo(beforeB);
    }

    @Test
    void generator_createsSlotsOnlyForOwnInstructorsAndCars() throws Exception {
        var before = snapshot(b);

        // without ids: for "all" instructors and cars
        call(a.token(), POST, "/api/slot-generator/generate", Map.of("days", 2)).andExpect(status().isOk());
        // own and foreign ids together: the foreign ones are ignored like unknown ones
        call(a.token(), POST, "/api/slot-generator/generate", Map.of(
                "instructorIds", List.of(a.instructor(), b.instructor()),
                "carIds", List.of(a.car(), b.car()),
                "days", 2)).andExpect(status().isOk());

        assertThat(snapshot(b)).isEqualTo(before);
        assertThat(jdbcTemplate.queryForList("""
                SELECT DISTINCT school_id || '/' || instructor_id || '/' || car_id FROM schedule_slots
                WHERE start_time = '08:00'
                """, String.class)).containsExactly(a.id() + "/" + a.instructor() + "/" + a.car());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM schedule_slots WHERE start_time = '08:00'", Integer.class)).isEqualTo(4);
    }

    // ---- uniqueness ----

    @ParameterizedTest
    @CsvSource({
            "/api/cars, name, Shared",
            "/api/instructors, name, Shared",
            "/api/students, phoneNumber, 380777777777"})
    void sameValue_isAllowedInDifferentSchools_butNotWithinOne(String url, String field, String value)
            throws Exception {
        Map<String, Object> body = new java.util.HashMap<>(Map.of("name", "Someone", "lessonPrice", 100));
        body.put(field, value);

        call(a.token(), POST, url, body).andExpect(status().isCreated());
        call(b.token(), POST, url, body).andExpect(status().isCreated());

        call(a.token(), POST, url, body).andExpect(status().isConflict());
        call(b.token(), POST, url, body).andExpect(status().isConflict());
    }

    @ParameterizedTest
    @ValueSource(strings = {"cars", "instructors"})
    void renaming_toNameUsedInAnotherSchool_returns200(String resource) throws Exception {
        String nameInB = resource.equals("cars") ? "Car B" : "Instructor B";
        var before = snapshot(b);

        call(a.token(), PUT, "/api/" + resource + "/" + idOf(a, resource),
                Map.of("name", nameInB, "lessonPrice", 100))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(nameInB));

        assertThat(snapshot(b)).isEqualTo(before);
    }

    @Test
    void updatingStudent_toPhoneUsedInAnotherSchool_returns200() throws Exception {
        call(a.token(), PUT, "/api/students/" + a.student(),
                Map.of("name", "Student A", "phoneNumber", "380500000002"))
                .andExpect(status().isOk());
    }

    // ---- schedule conflicts ----

    @Test
    void lessonOfAnotherSchool_doesNotPreventBookingAtTheSameTime() throws Exception {
        call(b.token(), POST, "/api/schedule", slot(b.instructor(), b.car(), b.student(), "18:00", "19:00"))
                .andExpect(status().isCreated());

        call(a.token(), POST, "/api/schedule", slot(a.instructor(), a.car(), a.student(), "18:00", "19:00"))
                .andExpect(status().isCreated());
        // while the own lesson does
        call(a.token(), POST, "/api/schedule", slot(a.instructor(), a.car(), a.student(), "18:30", "19:30"))
                .andExpect(status().isConflict());
    }

    @Test
    void weekendOfAnotherSchool_doesNotHideFreeSlots() throws Exception {
        call(b.token(), POST, "/api/weekends", List.of(weekend(b.instructor(), "12:00", "13:00")))
                .andExpect(status().isCreated());

        assertThat(ids(b.token(), "/api/schedule/search?booked=false")).isEmpty();
        assertThat(ids(a.token(), "/api/schedule/search?booked=false")).containsExactly(a.freeSlot());
    }

    @ParameterizedTest
    @ValueSource(strings = {"students", "cars", "instructors"})
    void deletingOwnObject_doesNotTouchSlotsOfAnotherSchool(String resource) throws Exception {
        var before = snapshot(b);

        call(a.token(), DELETE, "/api/" + resource + "/" + idOf(a, resource), null)
                .andExpect(status().isNoContent());

        assertThat(snapshot(b)).isEqualTo(before);
        assertThat(ids(a.token(), "/api/schedule/search?booked=true")).isEmpty();
        assertThat(ids(b.token(), "/api/schedule/search?booked=true")).containsExactly(b.lesson());
    }

    // ---- users ----

    @Test
    void users_areSeparatedBySchool() throws Exception {
        var before = snapshot(b);
        assertThat(ids(a.token(), "/api/users/all")).containsExactly(a.adminId());
        assertThat(ids(b.token(), "/api/users/all")).containsExactly(b.adminId());

        call(a.token(), DELETE, "/api/users/" + b.adminId(), null).andExpect(status().isNotFound());
        call(a.token(), PUT, "/api/admin/users/" + b.adminId() + "/roles",
                Map.of("roleNames", List.of("ROLE_USER"))).andExpect(status().isNotFound());

        assertThat(snapshot(b)).isEqualTo(before);
    }

    @Test
    void registeredUser_getsIntoDefaultSchool() throws Exception {
        call(null, POST, "/api/auth/registration", Map.of(
                "email", "new@avtodiva.test", "password", PASSWORD, "repeatPassword", PASSWORD,
                "firstName", "New", "lastName", "User")).andExpect(status().isCreated());

        long id = userRepository.findByEmail("new@avtodiva.test").orElseThrow().getId();
        assertThat(schoolOf("users", id)).isEqualTo(DEFAULT_SCHOOL_ID);
        assertThat(ids(b.token(), "/api/users/all")).containsExactly(b.adminId());
    }

    // ---- inserts ----

    @Test
    void createdObjects_getSchoolOfTheirAdmin() {
        for (SchoolData school : List.of(a, b)) {
            assertThat(schoolOf("instructors", school.instructor())).isEqualTo(school.id());
            assertThat(schoolOf("schedule_template", school.template())).isEqualTo(school.id());
            assertThat(schoolOf("cars", school.car())).isEqualTo(school.id());
            assertThat(schoolOf("students", school.student())).isEqualTo(school.id());
            assertThat(schoolOf("schedule_slots", school.lesson())).isEqualTo(school.id());
            assertThat(schoolOf("weekends", school.weekend())).isEqualTo(school.id());
        }
    }

    @Test
    void schoolIdInRequestBody_isIgnored() throws Exception {
        long id = readJson(call(a.token(), POST, "/api/cars",
                Map.of("name", "Injected", "lessonPrice", 1, "schoolId", b.id()))
                .andExpect(status().isCreated()).andReturn()).get("id").asLong();

        assertThat(schoolOf("cars", id)).isEqualTo(a.id());
    }

    // ---- no token ----

    @ParameterizedTest
    @CsvSource({
            "GET, /api/cars/all", "GET, /api/instructors/all", "GET, /api/students/all", "GET, /api/students/search",
            "GET, /api/schedule/search", "GET, /api/weekends/search", "GET, /api/template/all", "GET, /api/users/all",
            "GET, /api/cars/1", "PUT, /api/cars/1", "DELETE, /api/cars/1", "POST, /api/cars",
            "DELETE, /api/users/1", "PUT, /api/admin/users/1/roles", "POST, /api/slot-generator/generate"})
    void withoutToken_returns401(String method, String url) throws Exception {
        call(null, HttpMethod.valueOf(method), url, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }
}
