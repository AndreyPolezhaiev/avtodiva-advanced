package com.polezhaiev.avtodiva.school;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.changelog.ChangeSet;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Applies changesets 005 - 007 to a separate database that already contains data, as in production, and rolls it back. */
class SchoolsMigrationIntegrationTest extends AbstractIntegrationTest {

    private static final String DB_NAME = "schools_migration_test";
    private static final String CHANGESET_005 = "005__add_schools_and_lesson_price_to_slots.yaml";
    private static final String CHANGESET_006 = "006__drop_school_id_defaults.yaml";
    private static final String CHANGESET_007 = "007__school_onboarding.yaml";
    private static final List<String> TABLES_WITH_SCHOOL = List.of(
            "users", "instructors", "cars", "students", "schedule_template", "schedule_slots", "weekends");

    private Connection connection;
    private JdbcTemplate db;
    private Liquibase liquibase;

    @BeforeEach
    void createDatabaseWithDataBefore005() throws Exception {
        jdbcTemplate.execute("CREATE DATABASE " + DB_NAME);
        connection = DriverManager.getConnection(
                "jdbc:postgresql://%s:%d/%s".formatted(
                        POSTGRES.getHost(), POSTGRES.getMappedPort(5432), DB_NAME),
                POSTGRES.getUsername(), POSTGRES.getPassword());
        db = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        Database database = DatabaseFactory.getInstance()
                .findCorrectDatabaseImplementation(new JdbcConnection(connection));
        liquibase = new Liquibase("db/changelog/db.changelog-master.yaml",
                new ClassLoaderResourceAccessor(), database);

        List<ChangeSet> all = liquibase.listUnrunChangeSets(new Contexts(), new LabelExpression());
        int before005 = (int) all.stream().takeWhile(changeSet -> !isFrom(changeSet, CHANGESET_005)).count();
        liquibase.update(before005, "");
        connection.setAutoCommit(true);

        db.execute("""
                INSERT INTO users (email, password, first_name, last_name) VALUES ('a@a.test', 'x', 'A', 'A');
                INSERT INTO schedule_template (id) VALUES (1);
                INSERT INTO instructors (name, schedule_template_id) VALUES ('Instructor', 1);
                INSERT INTO cars (name, lesson_price) VALUES ('Car X', 500.50), ('Car Y', 700);
                INSERT INTO students (name, phone_number) VALUES ('Student', '380500000001');
                INSERT INTO weekends (id, date, start_time, end_time, instructor_id)
                    VALUES (1, '2026-01-01', '09:00', '10:00', 1);
                INSERT INTO schedule_slots (id, date, start_time, end_time, instructor_id, car_id, student_id, booked)
                    VALUES (1, '2026-01-02', '09:00', '10:00', 1, 1, 1, true),
                           (2, '2026-01-02', '10:00', '11:00', 1, 2, 1, true),
                           (3, '2026-01-02', '11:00', '12:00', 1, 1, null, false);
                """);
    }

    @AfterEach
    void dropDatabase() throws Exception {
        if (connection != null) {
            connection.close();
        }
        jdbcTemplate.execute("DROP DATABASE IF EXISTS " + DB_NAME + " WITH (FORCE)");
    }

    private static boolean isFrom(ChangeSet changeSet, String file) {
        return changeSet.getFilePath().endsWith(file);
    }

    /** Applies only 005, so that later migrations don't affect this test. */
    private int apply005() throws Exception {
        return apply(CHANGESET_005);
    }

    /** The changesets of the file must be the next ones to run. */
    private int apply(String file) throws Exception {
        int count = (int) liquibase.listUnrunChangeSets(new Contexts(), new LabelExpression()).stream()
                .filter(changeSet -> isFrom(changeSet, file)).count();
        liquibase.update(count, "");
        connection.setAutoCommit(true);
        return count;
    }

    private List<String> slotIndexes() {
        return db.queryForList("""
                SELECT indexdef FROM pg_indexes
                WHERE tablename = 'schedule_slots' AND indexname LIKE '%\\_active' ORDER BY indexname
                """, String.class);
    }

    /** Unique constraints and unique indexes of the tables whose uniqueness is changed by 005. */
    private List<String> uniqueness() {
        return db.queryForList("""
                SELECT conname || ' ' || pg_get_constraintdef(oid) FROM pg_constraint
                WHERE contype = 'u' AND conrelid::regclass::text IN ('students', 'users', 'schools')
                UNION ALL
                SELECT indexdef FROM pg_indexes
                WHERE tablename IN ('students', 'users', 'schools')
                  AND indexdef LIKE 'CREATE UNIQUE%' AND indexname NOT LIKE '%pkey'
                ORDER BY 1
                """, String.class);
    }

    private BigDecimal slotPrice(long id) {
        return db.queryForObject("SELECT lesson_price FROM schedule_slots WHERE id = ?", BigDecimal.class, id);
    }

    @Test
    void existingRowsAreAssignedToDefaultSchoolAndBookedSlotsGetPrice() throws Exception {
        apply005();

        for (String table : TABLES_WITH_SCHOOL) {
            assertThat(db.queryForList("SELECT DISTINCT school_id FROM " + table, Long.class))
                    .as(table).containsExactly(1L);
        }
        assertThat(slotPrice(1)).isEqualByComparingTo("500.50");
        assertThat(slotPrice(2)).isEqualByComparingTo("700");
        assertThat(slotPrice(3)).isNull();
        assertThatThrownBy(() -> db.update("UPDATE schedule_slots SET lesson_price = -1 WHERE id = 1"))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(slotIndexes()).hasSize(5)
                .allMatch(index -> index.contains("(school_id, ") && index.endsWith("WHERE (is_deleted = false)"));
    }

    @Test
    void uniqueConstraintsAreReplacedWithPartialIndexes() throws Exception {
        apply005();

        assertThat(uniqueness()).containsExactlyInAnyOrder(
                "CREATE UNIQUE INDEX uk_schools_slug_active ON public.schools USING btree (slug) "
                        + "WHERE (is_deleted = false)",
                "CREATE UNIQUE INDEX uk_students_school_id_phone_number_active ON public.students USING btree "
                        + "(school_id, phone_number) WHERE (is_deleted = false)",
                "CREATE UNIQUE INDEX uk_users_email_active ON public.users USING btree (email) "
                        + "WHERE (is_deleted = false)");
    }

    @Test
    void studentPhoneIsUniqueOnlyWithinSchool() throws Exception {
        apply005();

        // the sequence was moved past the explicitly inserted id 1
        assertThat(db.queryForObject(
                "INSERT INTO schools (name, slug) VALUES ('Second', 'second') RETURNING id", Long.class))
                .isEqualTo(2L);

        db.update("INSERT INTO students (name, phone_number, school_id) VALUES ('Other', '380500000001', 2)");
        assertThatThrownBy(() -> db.update(
                "INSERT INTO students (name, phone_number, school_id) VALUES ('Dup', '380500000001', 1)"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private List<String> schoolIdDefaults() {
        return db.queryForList("""
                SELECT table_name || '=' || column_default FROM information_schema.columns
                WHERE table_schema = 'public' AND column_name = 'school_id' AND column_default IS NOT NULL
                """, String.class);
    }

    @Test
    void changeset006_dropsDefaultSchool_andRollbackRestoresIt() throws Exception {
        String insertWithoutSchool = "INSERT INTO cars (name) VALUES ('No school')";
        String[] allDefaults = TABLES_WITH_SCHOOL.stream().map(table -> table + "=1").toArray(String[]::new);
        apply005();
        assertThat(schoolIdDefaults()).containsExactlyInAnyOrder(allDefaults);

        int count = apply(CHANGESET_006);

        assertThat(count).isEqualTo(1);
        assertThat(schoolIdDefaults()).isEmpty();
        assertThatThrownBy(() -> db.update(insertWithoutSchool)).isInstanceOf(DataIntegrityViolationException.class);

        liquibase.rollback(count, "");
        connection.setAutoCommit(true);

        assertThat(schoolIdDefaults()).containsExactlyInAnyOrder(allDefaults);
        assertThat(db.update(insertWithoutSchool)).isEqualTo(1);
    }

    @Test
    void changeset007_changesSchoolsAndUsers_andRollbackRestoresThem() throws Exception {
        String insertUnknownStatus = "INSERT INTO schools (name, slug, status) VALUES ('S', 's', 'Active')";
        String insertUserWithoutName = "INSERT INTO users (email, password, school_id) VALUES (?, 'x', 1)";
        apply005();
        apply(CHANGESET_006);

        int count = apply(CHANGESET_007);

        assertThat(db.queryForObject("SELECT status FROM schools WHERE id = 1", String.class)).isEqualTo("ACTIVE");
        assertThatThrownBy(() -> db.update(insertUnknownStatus)).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(db.update(insertUserWithoutName, "b@b.test")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM users WHERE password_changed_at IS NULL", Integer.class))
                .isEqualTo(2);

        liquibase.rollback(count, "");
        connection.setAutoCommit(true);

        assertThat(db.queryForObject("SELECT first_name || last_name FROM users WHERE email = 'b@b.test'",
                String.class)).isEmpty();
        assertThat(db.queryForObject("SELECT first_name FROM users WHERE email = 'a@a.test'", String.class))
                .isEqualTo("A");
        assertThatThrownBy(() -> db.update(insertUserWithoutName, "c@c.test"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(db.update(insertUnknownStatus)).isEqualTo(1);
        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_name = 'users' AND column_name = 'password_changed_at'
                """, Integer.class)).isZero();
    }

    @Test
    void rollbackRestoresPreviousSchemaAndKeepsData() throws Exception {
        List<String> indexesBefore = slotIndexes();
        List<String> uniquenessBefore = uniqueness();
        int count = apply005();

        liquibase.rollback(count, "");
        connection.setAutoCommit(true);

        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND (column_name = 'school_id' OR table_name = 'schools'
                       OR (table_name = 'schedule_slots' AND column_name = 'lesson_price'))
                """, Integer.class)).isZero();
        assertThat(slotIndexes()).isEqualTo(indexesBefore);
        assertThat(uniqueness()).isEqualTo(uniquenessBefore).hasSize(4);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM schedule_slots", Integer.class)).isEqualTo(3);
        assertThatThrownBy(() -> db.update(
                "INSERT INTO students (name, phone_number) VALUES ('Dup', '380500000001')"))
                .isInstanceOf(DataIntegrityViolationException.class);

        // and can be applied again
        assertThat(apply005()).isEqualTo(count);
    }
}
