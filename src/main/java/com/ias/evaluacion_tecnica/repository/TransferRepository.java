package com.ias.evaluacion_tecnica.repository;

import com.ias.evaluacion_tecnica.model.Transfer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TransferRepository extends JpaRepository<Transfer, String> {

    Optional<Transfer> findByClientIdAndIdempotencyKey(String clientId, String idempotencyKey);
}

