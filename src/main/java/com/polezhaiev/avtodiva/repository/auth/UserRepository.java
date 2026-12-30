package com.polezhaiev.avtodiva.repository.auth;

import com.polezhaiev.avtodiva.model.auth.RoleName;
import com.polezhaiev.avtodiva.model.auth.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    /** Among all schools: used to check that an email is free. */
    Optional<User> findByEmail(String email);

    // For authentication: with the school, because its status is checked. Users of a deleted school are not found.
    @Query("""
            SELECT u FROM User u LEFT JOIN FETCH u.roles JOIN FETCH u.school s
            WHERE u.email = :email AND s.isDeleted = false
            """)
    Optional<User> findByEmailWithSchool(String email);

    @Query("""
            SELECT u FROM User u LEFT JOIN FETCH u.roles JOIN FETCH u.school s
            WHERE u.id = :id AND s.isDeleted = false
            """)
    Optional<User> findByIdWithSchool(Long id);

    // User has no @TenantId, so administration of users must use these methods instead of findAll / findById
    List<User> findAllBySchoolId(Long schoolId);
    Optional<User> findByIdAndSchoolId(Long id, Long schoolId);
    long countBySchoolIdAndRolesName(Long schoolId, RoleName roleName);
}