package com.ias.evaluacion_tecnica.repository;

import com.ias.evaluacion_tecnica.model.Movement;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface MovementRepository extends JpaRepository<Movement, String> {

    String QUERY_TIMEOUT_HINT = "jakarta.persistence.query.timeout";
    String QUERY_TIMEOUT_MS = "2000";

    @QueryHints(@QueryHint(name = QUERY_TIMEOUT_HINT, value = QUERY_TIMEOUT_MS))
    @Query("""
            select m from Movement m
            where m.accountNumber = :accountNumber
              and m.timestamp >= :from and m.timestamp < :to
            order by m.timestamp desc, m.id desc
            """)
    List<Movement> findFirstPage(@Param("accountNumber") String accountNumber,
                                 @Param("from") Instant from,
                                 @Param("to") Instant to,
                                 Limit limit);

    @QueryHints(@QueryHint(name = QUERY_TIMEOUT_HINT, value = QUERY_TIMEOUT_MS))
    @Query("""
            select m from Movement m
            where m.accountNumber = :accountNumber
              and m.timestamp >= :from and m.timestamp < :to
              and (m.timestamp < :cursorTimestamp
                   or (m.timestamp = :cursorTimestamp and m.id < :cursorId))
            order by m.timestamp desc, m.id desc
            """)
    List<Movement> findNextPage(@Param("accountNumber") String accountNumber,
                                @Param("from") Instant from,
                                @Param("to") Instant to,
                                @Param("cursorTimestamp") Instant cursorTimestamp,
                                @Param("cursorId") String cursorId,
                                Limit limit);
}
