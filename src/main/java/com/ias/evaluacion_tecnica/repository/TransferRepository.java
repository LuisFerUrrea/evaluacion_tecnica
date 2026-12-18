package com.ias.evaluacion_tecnica.repository;

import com.ias.evaluacion_tecnica.model.Transfer;
import com.ias.evaluacion_tecnica.model.TransferStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TransferRepository extends JpaRepository<Transfer, String> {

    Optional<Transfer> findByClientIdAndIdempotencyKey(String clientId, String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Transfer t where t.id = :id")
    Optional<Transfer> findByIdForUpdate(@Param("id") String id);

    @Query("""
            select t.id from Transfer t
            where t.status in :statuses
              and t.requiresReconciliation = false
              and (t.nextAttemptAt is null or t.nextAttemptAt <= :now)
              and (t.leaseUntil is null or t.leaseUntil < :now)
            order by t.createdAt
            """)
    List<String> findDispatchableIds(@Param("statuses") Collection<TransferStatus> statuses,
                                     @Param("now") Instant now,
                                     Limit limit);
}
