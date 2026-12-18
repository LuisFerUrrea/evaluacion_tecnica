package com.ias.evaluacion_tecnica.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

@Entity
@Table(name = "transfers",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_transfers_client_idempotency", columnNames = {"client_id", "idempotency_key"}),
                @UniqueConstraint(name = "uk_transfers_network_reference", columnNames = {"network_reference"})
        },
        indexes = {
                @Index(name = "idx_transfers_status_next_attempt", columnList = "status, next_attempt_at")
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

    @Column(name = "network_reference", length = 20)
    private String networkReference;

    @Column(name = "dispatch_attempts", nullable = false)
    private int dispatchAttempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "first_sent_at")
    private Instant firstSentAt;

    @Column(name = "lease_until")
    private Instant leaseUntil;

    @Column(name = "requires_reconciliation", nullable = false)
    private boolean requiresReconciliation;

    @Column(name = "reversed", nullable = false)
    private boolean reversed;

    @Column(name = "last_network_status", length = 40)
    private String lastNetworkStatus;

    @Version
    @Column(name = "version")
    private Long version;
}
