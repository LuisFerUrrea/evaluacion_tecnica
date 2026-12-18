package com.ias.evaluacion_tecnica.service;

import com.ias.evaluacion_tecnica.dto.TransferRequest;
import com.ias.evaluacion_tecnica.dto.TransferResponse;
import com.ias.evaluacion_tecnica.exception.BusinessErrorCode;
import com.ias.evaluacion_tecnica.exception.BusinessRuleException;
import com.ias.evaluacion_tecnica.exception.ForbiddenAccessException;
import com.ias.evaluacion_tecnica.exception.IdempotencyConflictException;
import com.ias.evaluacion_tecnica.exception.ResourceNotFoundException;
import com.ias.evaluacion_tecnica.model.Account;
import com.ias.evaluacion_tecnica.model.AccountStatus;
import com.ias.evaluacion_tecnica.model.Movement;
import com.ias.evaluacion_tecnica.model.Transfer;
import com.ias.evaluacion_tecnica.model.TransferStatus;
import com.ias.evaluacion_tecnica.repository.AccountRepository;
import com.ias.evaluacion_tecnica.repository.MovementRepository;
import com.ias.evaluacion_tecnica.repository.TransferRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransferService {

    static final BigDecimal MIN_AMOUNT = new BigDecimal("1000");
    static final BigDecimal MAX_AMOUNT = new BigDecimal("20000000");
    static final BigDecimal GMF_RATE = new BigDecimal("0.004");
    private static final String DEBIT_TYPE = "DEBITO";
    private static final String TRANSFER_CONCEPT = "TRANSFERENCIA INTERBANCARIA";
    private static final String GMF_CONCEPT = "GMF 4X1000";
    private static final ZoneId BANK_ZONE = ZoneId.of("America/Bogota");

    private final AccountRepository accountRepository;
    private final MovementRepository movementRepository;
    private final TransferRepository transferRepository;

    public TransferService(AccountRepository accountRepository,
                           MovementRepository movementRepository,
                           TransferRepository transferRepository) {
        this.accountRepository = accountRepository;
        this.movementRepository = movementRepository;
        this.transferRepository = transferRepository;
    }

    public record TransferResult(TransferResponse response, boolean replayed) {
    }

    @Transactional
    public TransferResult createTransfer(String clientId, String idempotencyKey, TransferRequest request) {
        String fingerprint = fingerprint(request);
        Account account = accountRepository.findByIdForUpdate(request.sourceAccount())
                .orElseThrow(() -> new ResourceNotFoundException("La cuenta origen no existe"));

        Optional<Transfer> existing = transferRepository.findByClientIdAndIdempotencyKey(clientId, idempotencyKey);
        if (existing.isPresent()) {
            return new TransferResult(replay(existing.get(), fingerprint), true);
        }

        validateOwnership(account, clientId);
        validateAccountStatus(account);
        validateAmount(request.amount());
        BigDecimal gmf = calculateGmf(account, request.amount());
        BigDecimal total = request.amount().add(gmf);
        validateFunds(account, total);

        Transfer transfer = buildTransfer(clientId, idempotencyKey, fingerprint, request, gmf);
        debit(account, transfer, total);
        transferRepository.saveAndFlush(transfer);
        return new TransferResult(TransferResponse.from(transfer), false);
    }

    @Transactional(readOnly = true)
    public TransferResponse getTransfer(String clientId, String transferId) {
        Transfer transfer = transferRepository.findById(transferId)
                .orElseThrow(() -> new ResourceNotFoundException("La transferencia no existe"));
        if (!transfer.getClientId().equals(clientId)) {
            throw new ForbiddenAccessException("La transferencia no pertenece al cliente");
        }
        return TransferResponse.from(transfer);
    }

    BigDecimal calculateGmf(Account account, BigDecimal amount) {
        if (account.isGmfExempt()) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        }
        return amount.multiply(GMF_RATE).setScale(2, RoundingMode.HALF_UP);
    }

    String fingerprint(TransferRequest request) {
        String canonical = String.join("|",
                request.sourceAccount(), request.destinationBank(), request.destinationAccount(),
                request.beneficiaryDocumentType(), request.beneficiaryDocumentNumber(),
                request.beneficiaryName(), request.amount().stripTrailingZeros().toPlainString());
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    private TransferResponse replay(Transfer transfer, String fingerprint) {
        if (!transfer.getRequestFingerprint().equals(fingerprint)) {
            throw new IdempotencyConflictException("La Idempotency-Key ya fue usada con un cuerpo diferente");
        }
        return TransferResponse.from(transfer);
    }

    private void validateOwnership(Account account, String clientId) {
        if (!account.getClientId().equals(clientId)) {
            throw new ForbiddenAccessException("La cuenta origen no pertenece al cliente");
        }
    }

    private void validateAccountStatus(Account account) {
        if (account.getStatus() != AccountStatus.ACTIVA) {
            throw new BusinessRuleException(BusinessErrorCode.CUENTA_BLOQUEADA, "La cuenta origen no esta activa");
        }
    }

    private void validateAmount(BigDecimal amount) {
        if (amount.compareTo(MIN_AMOUNT) < 0 || amount.compareTo(MAX_AMOUNT) > 0) {
            throw new BusinessRuleException(BusinessErrorCode.VALOR_FUERA_DE_RANGO,
                    "El valor debe estar entre 1000 y 20000000 COP");
        }
    }

    private void validateFunds(Account account, BigDecimal total) {
        if (account.availableBalance().compareTo(total) < 0) {
            throw new BusinessRuleException(BusinessErrorCode.FONDOS_INSUFICIENTES,
                    "Saldo disponible insuficiente para valor + GMF");
        }
    }

    private Transfer buildTransfer(String clientId, String idempotencyKey, String fingerprint,
                                   TransferRequest request, BigDecimal gmf) {
        Transfer transfer = new Transfer();
        transfer.setId(UUID.randomUUID().toString());
        transfer.setClientId(clientId);
        transfer.setSourceAccount(request.sourceAccount());
        transfer.setDestinationBank(request.destinationBank());
        transfer.setDestinationAccount(request.destinationAccount());
        transfer.setBeneficiaryDocumentType(request.beneficiaryDocumentType());
        transfer.setBeneficiaryDocumentNumber(request.beneficiaryDocumentNumber());
        transfer.setBeneficiaryName(request.beneficiaryName());
        transfer.setAmount(request.amount());
        transfer.setGmf(gmf);
        transfer.setStatus(TransferStatus.REGISTRADA);
        transfer.setIdempotencyKey(idempotencyKey);
        transfer.setRequestFingerprint(fingerprint);
        transfer.setExternalReference("TRF-" + transfer.getId().substring(0, 8).toUpperCase());
        transfer.setNetworkReference(networkReference());
        transfer.setCreatedAt(LocalDateTime.now(BANK_ZONE));
        return transfer;
    }

    static String networkReference() {
        return "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 19).toUpperCase();
    }

    private void debit(Account account, Transfer transfer, BigDecimal total) {
        account.setAccountingBalance(account.getAccountingBalance().subtract(total));
        Instant now = transfer.getCreatedAt().atZone(BANK_ZONE).toInstant();
        String reference = transfer.getExternalReference();
        Movement transferMovement = new Movement(newMovementId(), account.getAccountNumber(), now, DEBIT_TYPE,
                TRANSFER_CONCEPT, transfer.getAmount(), reference);
        Movement gmfMovement = new Movement(newMovementId(), account.getAccountNumber(), now, DEBIT_TYPE,
                GMF_CONCEPT, transfer.getGmf(), reference);
        movementRepository.saveAll(List.of(transferMovement, gmfMovement));
    }

    private String newMovementId() {
        return "M-" + UUID.randomUUID();
    }
}
