package com.polezhaiev.avtodiva.repository;

import com.polezhaiev.avtodiva.model.School;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface SchoolRepository extends JpaRepository<School, Long> {
    /** Soft-deleted schools don't count, see @SQLRestriction in {@link School}. */
    boolean existsBySlug(String slug);

    /** Locks the row until the end of the transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM School s WHERE s.id = :id")
    Optional<School> findByIdForUpdate(Long id);
}
