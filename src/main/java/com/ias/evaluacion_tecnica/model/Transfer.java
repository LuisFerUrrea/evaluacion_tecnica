package com.ias.evaluacion_tecnica.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "transfers", uniqueConstraints = {
        @UniqueConstraint(name = "uk_transfers_client_idempotency", columnNames = {"client_id", "idempotency_key"})
})
@Getter
@Setter
@NoArgsConstructor
public class Transfer {

    @Id
    @Column(name = "id", length = 36)
    private String id;

    @Column(name = "client_id", nullable = false, length = 30)
    private String clientId;

    @Column(name = "source_account", nullable = false, length = 20)
    private String sourceAccount;

    @Column(name = "destination_bank", nullable = false, length = 10)
    private String destinationBank;

    @Column(name = "destination_account", nullable = false, length = 30)
    private String destinationAccount;

    @Column(name = "beneficiary_document_type", nullable = false, length = 5)
    private String beneficiaryDocumentType;

    @Column(name = "beneficiary_document_number", nullable = false, length = 20)
    private String beneficiaryDocumentNumber;

    @Column(name = "beneficiary_name", nullable = false, length = 100)
    private String beneficiaryName;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "gmf", nullable = false, precision = 19, scale = 2)
    private BigDecimal gmf;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TransferStatus status;

    @Column(name = "idempotency_key", nullable = false, length = 36)
    private String idempotencyKey;

    @Column(name = "request_fingerprint", nullable = false, length = 64)
    private String requestFingerprint;

    @Column(name = "external_reference", length = 60)
    private String externalReference;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}

