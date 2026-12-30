package com.polezhaiev.avtodiva.school;

import com.polezhaiev.avtodiva.AbstractIntegrationTest;
import com.polezhaiev.avtodiva.model.School;
import com.polezhaiev.avtodiva.model.SchoolStatus;
import com.polezhaiev.avtodiva.repository.SchoolRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Transactional // rolls back created schools: cleanDatabase() doesn't touch this table
class SchoolRepositoryIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private SchoolRepository schoolRepository;

    @Test
    void defaultSchoolIsCreatedByMigration() {
        School school = schoolRepository.findById(1L).orElseThrow();

        assertThat(school.getName()).isEqualTo("Avtodiva");
        assertThat(school.getSlug()).isEqualTo("avtodiva");
        assertThat(school.getStatus()).isEqualTo(SchoolStatus.ACTIVE);
        assertThat(school.getCreatedAt()).isNotNull();
        assertThat(school.isDeleted()).isFalse();
    }

    @Test
    void save_newSchool_doesNotCollideWithDefaultOne() {
        School saved = saveSchool("Second", "second");

        assertThat(saved.getId()).isGreaterThan(1L);
        assertThat(saved.getStatus()).isEqualTo(SchoolStatus.ACTIVE);
        assertThat(saved.getCreatedAt()).isNotNull();
    }

    private School saveSchool(String name, String slug) {
        School school = new School();
        school.setName(name);
        school.setSlug(slug);
        return schoolRepository.saveAndFlush(school);
    }

    @Test
    void save_withSlugOfDeletedSchool_succeeds() {
        School deleted = saveSchool("Old", "reused");
        schoolRepository.delete(deleted);
        schoolRepository.flush();

        assertThat(saveSchool("New", "reused").getId()).isNotEqualTo(deleted.getId());
    }

    @Test
    void save_withSlugOfActiveSchool_fails() {
        saveSchool("First", "taken");

        assertThatThrownBy(() -> saveSchool("Second", "taken"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
