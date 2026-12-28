package com.polezhaiev.avtodiva.repository.auth;

import com.polezhaiev.avtodiva.model.auth.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    /** Among all schools: used for login and registration. */
    Optional<User> findByEmail(String email);

    // User has no @TenantId, so administration of users must use these methods instead of findAll / findById
    List<User> findAllBySchoolId(Long schoolId);
    Optional<User> findByIdAndSchoolId(Long id, Long schoolId);
}