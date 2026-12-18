package com.ias.evaluacion_tecnica.service;

import com.ias.evaluacion_tecnica.client.PaymentInstruction;
import com.ias.evaluacion_tecnica.config.InterbankProperties;
import com.ias.evaluacion_tecnica.exception.ResourceNotFoundException;
import com.ias.evaluacion_tecnica.model.Account;
import com.ias.evaluacion_tecnica.model.Movement;
import com.ias.evaluacion_tecnica.model.Transfer;
import com.ias.evaluacion_tecnica.model.TransferStatus;
import com.ias.evaluacion_tecnica.repository.AccountRepository;
import com.ias.evaluacion_tecnica.repository.MovementRepository;
import com.ias.evaluacion_tecnica.repository.TransferRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Transiciones de estado del outbox de transferencias. Cada metodo es una transaccion corta;
 * ninguna llamada HTTP ocurre dentro de ellas.
 */
@Service
public class TransferDispatchStateService {

    private static final Logger LOG = LoggerFactory.getLogger(TransferDispatchStateService.class);
    private static final Set<TransferStatus> PENDING = EnumSet.of(TransferStatus.REGISTRADA, TransferStatus.EN_PROCESO);
    private static final String CREDIT_TYPE = "CREDITO";
    private static final String AMOUNT_REVERSAL_CONCEPT = "REVERSO TRANSFERENCIA RECHAZADA";
    private static final String GMF_REVERSAL_CONCEPT = "REVERSO GMF 4X1000";

    private final TransferRepository transferRepository;
    private final AccountRepository accountRepository;
    private final MovementRepository movementRepository;
    private final InterbankProperties.Dispatcher settings;
    private final Clock clock;

    public TransferDispatchStateService(TransferRepository transferRepository,
                                        AccountRepository accountRepository,
                                        MovementRepository movementRepository,
                                        InterbankProperties properties,
                                        Clock clock) {
        this.transferRepository = transferRepository;
        this.accountRepository = accountRepository;
        this.movementRepository = movementRepository;
        this.settings = properties.dispatcher();
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<String> findDispatchableIds() {
        return transferRepository.findDispatchableIds(PENDING, clock.instant(), Limit.of(settings.batchSize()));
    }

    @Transactional
    public Optional<DispatchTask> claim(String transferId) {
        Instant now = clock.instant();
        Optional<Transfer> candidate = transferRepository.findByIdForUpdate(transferId)
                .filter(transfer -> isClaimable(transfer, now));
        if (candidate.isEmpty()) {
            return Optional.empty();
        }
        Transfer transfer = candidate.get();
        if (transfer.getDispatchAttempts() >= settings.maxAttempts()) {
            flagForReconciliation(transfer, "MAXIMO_REINTENTOS");
            return Optional.empty();
        }
        transfer.setDispatchAttempts(transfer.getDispatchAttempts() + 1);
        transfer.setLeaseUntil(now.plus(settings.leaseDuration()));
        DispatchTask.Action action = DispatchTask.Action.QUERY;
        if (transfer.getStatus() == TransferStatus.REGISTRADA) {
            transfer.setStatus(TransferStatus.EN_PROCESO);
            transfer.setFirstSentAt(now);
            action = DispatchTask.Action.SEND;
        }
        boolean withinWindow = transfer.getFirstSentAt().plus(settings.idempotencyWindow()).isAfter(now);
        return Optional.of(new DispatchTask(transfer.getId(), action, toInstruction(transfer), withinWindow));
    }

    @Transactional
    public void applyAccepted(String transferId) {
        Transfer transfer = lock(transferId);
        if (isFinal(transfer)) {
            if (transfer.getStatus() == TransferStatus.RECHAZADA) {
                flagForReconciliation(transfer, "ACEPTADO_SOBRE_RECHAZADA");
            }
            return;
        }
        transfer.setStatus(TransferStatus.APLICADA);
        transfer.setLastNetworkStatus("ACEPTADO");
        transfer.setLeaseUntil(null);
        transfer.setNextAttemptAt(null);
        LOG.info("Transferencia {} aplicada (ref {})", transfer.getId(), transfer.getNetworkReference());
    }

    @Transactional
    public boolean applyRejected(String transferId) {
        Transfer transfer = lock(transferId);
        if (transfer.getStatus() == TransferStatus.APLICADA) {
            flagForReconciliation(transfer, "RECHAZO_SOBRE_APLICADA");
            return false;
        }
        if (transfer.isReversed() || transfer.getStatus() == TransferStatus.RECHAZADA) {
            return false;
        }
        Account account = accountRepository.findByIdForUpdate(transfer.getSourceAccount())
                .orElseThrow(() -> new ResourceNotFoundException("La cuenta origen no existe"));
        account.setAccountingBalance(account.getAccountingBalance().add(transfer.getAmount()).add(transfer.getGmf()));
        Instant now = clock.instant();
        movementRepository.saveAll(List.of(
                credit(transfer, now, AMOUNT_REVERSAL_CONCEPT, transfer.getAmount()),
                credit(transfer, now, GMF_REVERSAL_CONCEPT, transfer.getGmf())));
        transfer.setReversed(true);
        transfer.setStatus(TransferStatus.RECHAZADA);
        transfer.setLastNetworkStatus("RECHAZADO");
        transfer.setLeaseUntil(null);
        transfer.setNextAttemptAt(null);
        LOG.info("Transferencia {} rechazada y reversada (cuenta {})", transfer.getId(),
                SensitiveDataMasker.mask(transfer.getSourceAccount()));
        return true;
    }

    @Transactional
    public void scheduleRetry(String transferId, String reason) {
        Transfer transfer = lock(transferId);
        if (isFinal(transfer)) {
            return;
        }
        transfer.setLastNetworkStatus(reason);
        transfer.setLeaseUntil(null);
        if (transfer.getDispatchAttempts() >= settings.maxAttempts()) {
            flagForReconciliation(transfer, reason + "_MAXIMO_REINTENTOS");
            return;
        }
        transfer.setNextAttemptAt(clock.instant().plus(RetryBackoff.delayFor(transfer.getDispatchAttempts(),
                settings.initialBackoff(), settings.maxBackoff())));
    }

    @Transactional
    public void markForReconciliation(String transferId, String reason) {
        Transfer transfer = lock(transferId);
        if (!isFinal(transfer)) {
            flagForReconciliation(transfer, reason);
        }
    }

    private boolean isClaimable(Transfer transfer, Instant now) {
        return PENDING.contains(transfer.getStatus())
                && !transfer.isRequiresReconciliation()
                && (transfer.getLeaseUntil() == null || transfer.getLeaseUntil().isBefore(now))
                && (transfer.getNextAttemptAt() == null || !transfer.getNextAttemptAt().isAfter(now));
    }

    private boolean isFinal(Transfer transfer) {
        return transfer.getStatus() == TransferStatus.APLICADA || transfer.getStatus() == TransferStatus.RECHAZADA;
    }

    private void flagForReconciliation(Transfer transfer, String reason) {
        transfer.setRequiresReconciliation(true);
        transfer.setLastNetworkStatus(reason);
        transfer.setLeaseUntil(null);
        LOG.warn("Transferencia {} requiere conciliacion manual: {}", transfer.getId(), reason);
    }

    private Transfer lock(String transferId) {
        return transferRepository.findByIdForUpdate(transferId)
                .orElseThrow(() -> new ResourceNotFoundException("La transferencia no existe"));
    }

    private Movement credit(Transfer transfer, Instant now, String concept, BigDecimal amount) {
        return new Movement("M-" + UUID.randomUUID(), transfer.getSourceAccount(), now, CREDIT_TYPE, concept,
                amount, transfer.getExternalReference());
    }

    private PaymentInstruction toInstruction(Transfer transfer) {
        return new PaymentInstruction(transfer.getNetworkReference(), transfer.getDestinationBank(),
                transfer.getDestinationAccount(), transfer.getBeneficiaryDocumentType(),
                transfer.getBeneficiaryDocumentNumber(), transfer.getAmount());
    }
}
